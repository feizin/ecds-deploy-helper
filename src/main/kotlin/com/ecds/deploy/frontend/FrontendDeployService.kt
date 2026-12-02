package com.ecds.deploy.frontend

import com.ecds.deploy.config.ServerConfig
import com.ecds.deploy.config.ServiceConfig
import com.ecds.deploy.ssh.SshClient
import com.ecds.deploy.ssh.SshManager
import com.intellij.openapi.project.Project
import java.text.SimpleDateFormat
import java.util.Date

class FrontendDeployService(private val project: Project) {

    fun deploy(
        service: ServiceConfig,
        server: ServerConfig,
        password: String,
        distPath: String,
        onLog: (String) -> Unit,
        onProgress: ((currentFile: String, uploadedBytes: Long, totalBytes: Long) -> Unit)? = null
    ): Boolean {
        val deployPath = service.deployPath.trim().trimEnd('/')
        if (deployPath.isBlank()) {
            onLog("错误: 部署路径不能为空")
            return false
        }

        var hasWarnings = false

        onLog("[1/5] 连接服务器 ${server.host}:${server.port}")
        if (!SshManager.connect(server, password)) {
            val error = SshManager.lastError(server) ?: "SSH 连接失败"
            onLog("连接失败: $error")
            return false
        }

        val sshClient = SshManager.getClient(server, password)

        // 上传前命令
        if (service.preUploadCommand.isNotBlank()) {
            onLog("[2/5] 执行上传前命令: ${service.preUploadCommand}")
            val result = sshClient.executeCommand(service.preUploadCommand, workingDir = deployPath.parentDir())
            if (!result.success) {
                hasWarnings = true
                onLog("上传前命令执行失败 (exitCode=${result.exitCode})，继续部署: ${result.stderr}")
            } else {
                onLog("上传前命令执行完成")
            }
        }

        // 备份
        onLog("[3/5] 备份服务器历史文件")
        val backupResult = backupRemoteDirectory(sshClient, service, deployPath, onLog)
        if (!backupResult.success) {
            onLog("备份失败，已中断部署，未上传新文件。请检查远程目录和备份目录状态")
            return false
        }
        val backupDir = backupResult.backupDir

        // 上传
        onLog("[4/5] 上传构建产物到远程目录: $deployPath")
        val uploadResult = sshClient.uploadDirectory(
            localDir = distPath,
            remoteDir = deployPath,
            onProgress = { currentFile, uploadedBytes, totalBytes ->
                val percent = if (totalBytes > 0) (uploadedBytes * 100 / totalBytes) else 0
                onLog("上传进度: $percent% ($uploadedBytes / $totalBytes bytes) - $currentFile")
                onProgress?.invoke(currentFile, uploadedBytes, totalBytes)
            }
        )

        if (!uploadResult.success) {
            onLog("上传失败: ${uploadResult.errorMessage}")
            if (backupDir != null) {
                onLog("正在从备份恢复...")
                val rollbackResult = sshClient.executeCommand(
                    """rm -rf "$deployPath" && mv "$backupDir" "$deployPath""""
                )
                if (rollbackResult.success) {
                    onLog("已从备份恢复: $backupDir -> $deployPath")
                } else {
                    onLog("回滚失败 (exitCode=${rollbackResult.exitCode}): ${rollbackResult.stderr}")
                }
            }
            return false
        }

        onLog("上传完成，共 ${uploadResult.bytesTransferred} 字节")

        // 上传后命令
        if (service.postUploadCommand.isNotBlank()) {
            onLog("[5/5] 执行上传后命令: ${service.postUploadCommand}")
            val result = sshClient.executeCommand(service.postUploadCommand, workingDir = deployPath.parentDir())
            if (!result.success) {
                onLog("上传后命令执行失败 (exitCode=${result.exitCode}): ${result.stderr}")
                return false
            } else {
                onLog("上传后命令执行完成")
            }
        }

        // 清理旧备份
        if (!cleanupOldBackups(sshClient, service, deployPath, onLog)) {
            hasWarnings = true
        }

        val completionMessage = if (hasWarnings) {
            "========== 前端一键发版完成（有警告） =========="
        } else {
            "========== 前端一键发版完成 =========="
        }
        onLog(completionMessage)
        return true
    }

    private fun backupRemoteDirectory(
        sshClient: SshClient,
        service: ServiceConfig,
        deployPath: String,
        onLog: (String) -> Unit
    ): BackupResult {
        val backupRoot = service.remoteBackupPath.takeIf { it.isNotBlank() }
            ?: "${deployPath}_backups"
        val timestamp = SimpleDateFormat("yyyyMMddHHmmss").format(Date())
        val backupDir = "$backupRoot/ecds-$timestamp"

        // 检查远程部署目录是否存在且非空
        val checkResult = sshClient.executeCommand(
            """[ -d "$deployPath" ] && [ -n "$(ls -A "$deployPath" 2>/dev/null)" ] && echo "EXISTS" || echo "EMPTY""""
        )
        val directoryState = checkResult.stdout.trim()
        if (!checkResult.success || (directoryState != "EXISTS" && directoryState != "EMPTY")) {
            onLog("检查远程部署目录失败 (exitCode=${checkResult.exitCode}): ${checkResult.stderr}")
            return BackupResult(success = false, backupDir = null)
        }
        val hasContent = directoryState == "EXISTS"

        if (!hasContent) {
            onLog("远程部署目录为空或不存在，无需备份")
            val mkdirResult = sshClient.executeCommand("mkdir -p \"$deployPath\"")
            if (!mkdirResult.success) {
                onLog("创建远程部署目录失败: ${mkdirResult.stderr}")
                return BackupResult(success = false, backupDir = null)
            }
            return BackupResult(success = true, backupDir = null)
        }

        val backupCmd = """
            mkdir -p "$backupRoot" && \
            mv "$deployPath" "$backupDir" && \
            mkdir -p "$deployPath"
        """.trimIndent().replace("\\\n", " ")

        onLog("备份远程目录: $deployPath -> $backupDir")
        val result = sshClient.executeCommand(backupCmd)
        return if (result.success) {
            onLog("备份完成")
            BackupResult(success = true, backupDir = backupDir)
        } else {
            onLog("备份失败 (exitCode=${result.exitCode}): ${result.stderr}")
            BackupResult(success = false, backupDir = null)
        }
    }

    private fun cleanupOldBackups(
        sshClient: SshClient,
        service: ServiceConfig,
        deployPath: String,
        onLog: (String) -> Unit
    ): Boolean {
        val backupRoot = service.remoteBackupPath.takeIf { it.isNotBlank() }
            ?: "${deployPath}_backups"
        val count = service.backupCount.coerceAtLeast(1)

        onLog("清理旧备份，保留最近 $count 个")
        val result = sshClient.executeCommand(
            """find "$backupRoot" -maxdepth 1 -type d -name 'ecds-*' | sort -r | tail -n +$((count + 1)) | xargs -r rm -rf"""
        )
        return if (result.success) {
            true
        } else {
            onLog("清理旧备份失败: ${result.stderr}")
            false
        }
    }

    private fun String.parentDir(): String {
        return this.substringBeforeLast("/", "/")
    }

    private data class BackupResult(
        val success: Boolean,
        val backupDir: String?
    )
}
