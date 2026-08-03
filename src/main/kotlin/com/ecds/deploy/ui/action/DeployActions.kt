package com.ecds.deploy.ui.action

import com.ecds.deploy.config.DeploySettings
import com.ecds.deploy.frontend.FrontendBuildService
import com.ecds.deploy.frontend.FrontendDeployService
import com.ecds.deploy.maven.MavenBuildService
import com.ecds.deploy.ssh.SshManager
import com.ecds.deploy.ui.dialog.ServerConfigDialog
import com.ecds.deploy.ui.dialog.ServiceConfigDialog
import com.ecds.deploy.ui.panel.TabbedConsole
import com.ecds.deploy.ui.tree.ServiceTree
import com.ecds.deploy.icons.EcdsIcons
import com.intellij.icons.AllIcons
import icons.MavenIcons
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import kotlin.concurrent.thread

class AddServerAction(
    private val project: Project,
    private val onRefresh: () -> Unit
) : AnAction("添加服务器", "配置远程服务器信息", AllIcons.Nodes.Folder), DumbAware {

    override fun actionPerformed(e: AnActionEvent) {
        val dialog = ServerConfigDialog(project)
        if (dialog.showAndGet()) {
            dialog.result?.let {
                DeploySettings.getInstance(project).addServer(it, dialog.password)
                onRefresh()
            }
        }
    }
}

class AddServiceAction(
    private val project: Project,
    private val onRefresh: () -> Unit
) : AnAction("添加服务", "配置要部署的服务", AllIcons.Nodes.Artifact), DumbAware {

    override fun actionPerformed(e: AnActionEvent) {
        val dialog = ServiceConfigDialog(project)
        if (dialog.showAndGet()) {
            dialog.result?.let {
                DeploySettings.getInstance(project).addService(it)
                onRefresh()
            }
        }
    }
}

class BuildAction(
    private val project: Project,
    private val serviceTree: ServiceTree,
    private val tabbedConsole: TabbedConsole
) : AnAction("打包", "Maven 构建当前选中的服务", MavenIcons.MavenModule), DumbAware {

    override fun actionPerformed(e: AnActionEvent) {
        val service = serviceTree.getSelectedService() ?: return

        val serviceId = service.id
        tabbedConsole.getOrCreateConsole(serviceId, service.name)
        tabbedConsole.switchTo(serviceId)
        tabbedConsole.clear(serviceId)

        if (service.isFrontend) {
            tabbedConsole.info("开始构建前端服务: ${service.name}")
            thread(name = "ecds-frontend-build-${service.name}") {
                try {
                    val result = FrontendBuildService.build(service) { line ->
                        tabbedConsole.println(line)
                    }
                    if (result.success) {
                        tabbedConsole.info("前端构建成功，产物目录: ${result.distPath}")
                    } else {
                        tabbedConsole.error("前端构建失败: ${result.errorMessage ?: "exitCode=${result.exitCode}"}")
                    }
                } catch (ex: Exception) {
                    tabbedConsole.error("前端构建异常: ${ex.message}")
                }
            }
        } else {
            tabbedConsole.info("开始打包服务: ${service.name}")
            thread(name = "ecds-maven-build-${service.name}") {
                try {
                    val result = MavenBuildService(project).build(service.pomPath) { line ->
                        tabbedConsole.println(line)
                    }

                    if (result.success) {
                        if (result.jarPath != null) {
                            tabbedConsole.info("打包成功: ${result.jarPath}")
                        } else {
                            tabbedConsole.error("打包成功但未识别 JAR 产物")
                            tabbedConsole.info("诊断: pomPath=${service.pomPath}, jarPattern=${service.jarPattern}")
                            tabbedConsole.info("建议: 检查服务配置的 Maven 模块是否正确，或确认 target/ 目录存在 JAR")
                        }
                    } else {
                        tabbedConsole.error("打包失败: ${result.errorMessage ?: "exitCode=${result.exitCode}"}")
                    }
                } catch (ex: Exception) {
                    tabbedConsole.error("打包异常: ${ex.message}")
                }
            }
        }
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = serviceTree.getSelectedService() != null
    }
}

class UploadAction(
    private val project: Project,
    private val serviceTree: ServiceTree,
    private val tabbedConsole: TabbedConsole
) : AnAction("上传", "上传 JAR 到服务器", AllIcons.RunConfigurations.Remote), DumbAware {

    override fun actionPerformed(e: AnActionEvent) {
        val service = serviceTree.getSelectedService() ?: return
        val settings = DeploySettings.getInstance(project)
        val server = settings.getServerById(service.serverId)

        tabbedConsole.getOrCreateConsole(service.id, service.name)
        tabbedConsole.switchTo(service.id)
        tabbedConsole.clear(service.id)

        if (server == null) {
            tabbedConsole.error("未找到关联的服务器配置，请先配置服务器")
            return
        }

        if (service.isFrontend) {
            // 前端服务上传：备份 + 递归上传 dist 目录
            val distPath = service.outputDir.ifBlank { "dist" }
            val projectDir = java.io.File(service.projectPath, distPath)
            if (!projectDir.exists() || !projectDir.isDirectory) {
                tabbedConsole.error("未找到前端构建产物目录: ${projectDir.absolutePath}，请先执行打包")
                return
            }

            tabbedConsole.info("开始上传前端产物: ${projectDir.name} -> ${server.host}:${service.deployPath}")

            thread(name = "ecds-upload-${service.name}") {
                try {
                    tabbedConsole.info("连接服务器 ${server.host}:${server.port} ...")
                    val connected = SshManager.connect(server, settings.getPassword(server.id))
                    if (!connected) {
                        val errorDetail = SshManager.lastError(server)
                        tabbedConsole.error(errorDetail ?: "SSH 连接失败，请检查网络、IP、端口、用户名和密码")
                        return@thread
                    }
                    tabbedConsole.info("SSH 连接成功")

                    val sshClient = SshManager.getClient(server, settings.getPassword(server.id))

                    // 备份远程目录
                    if (service.backupCount > 0 && service.deployPath.isNotBlank()) {
                        val backupPath = if (service.remoteBackupPath.isNotBlank()) {
                            service.remoteBackupPath
                        } else {
                            "${service.deployPath}_backups"
                        }
                        val timestamp = java.text.SimpleDateFormat("yyyyMMddHHmmss").format(java.util.Date())
                        val backupDir = "$backupPath/ecds-$timestamp"

                        tabbedConsole.info("备份远程目录: ${service.deployPath} -> $backupDir")
                        val backupResult = sshClient.executeCommand(
                            "if [ -d '${service.deployPath}' ]; then mkdir -p '$backupPath' && cp -r '${service.deployPath}' '$backupDir' && echo 'backup_ok'; else echo 'no_source'; fi",
                            timeoutSeconds = 60
                        )
                        if (backupResult.stdout.contains("backup_ok")) {
                            tabbedConsole.info("备份完成")
                            // 清理旧备份，保留最近 N 个
                            sshClient.executeCommand(
                                "ls -dt ${backupPath}/ecds-* 2>/dev/null | tail -n +${service.backupCount + 1} | xargs rm -rf 2>/dev/null; true",
                                timeoutSeconds = 30
                            )
                        } else if (backupResult.stdout.contains("no_source")) {
                            tabbedConsole.info("远程目录不存在，跳过备份")
                        } else {
                            tabbedConsole.info("备份可能失败: ${backupResult.stdout}")
                        }
                    }

                    // 创建远程目录
                    tabbedConsole.info("创建远程目录: ${service.deployPath}")
                    val mkdirResult = sshClient.ensureRemoteDirectory(service.deployPath)
                    if (!mkdirResult.success) {
                        tabbedConsole.error("创建远程目录失败: ${mkdirResult.stderr}")
                        return@thread
                    }

                    // 递归上传 dist 目录
                    tabbedConsole.info("开始上传前端产物目录...")
                    val uploadResult = sshClient.uploadDirectory(
                        projectDir.absolutePath,
                        service.deployPath
                    ) { currentFile, uploadedBytes, totalBytes ->
                        val percent = if (totalBytes > 0) (uploadedBytes * 100 / totalBytes) else 0
                        tabbedConsole.println("上传进度: $percent% ($currentFile)")
                    }

                    if (uploadResult.success) {
                        tabbedConsole.info("前端产物上传成功")
                    } else {
                        tabbedConsole.error("前端产物上传失败: ${uploadResult.errorMessage}")
                    }
                } catch (ex: Exception) {
                    tabbedConsole.error("上传异常: ${ex.message}")
                }
            }
        } else {
            // 后端服务上传：上传 JAR
            val projectPath = project.basePath
            if (projectPath == null) {
                tabbedConsole.error("无法获取项目路径")
                return
            }

            val jarPath = MavenBuildService.findJarFile(projectPath, service.pomPath, service.jarPattern)
            if (jarPath == null) {
                tabbedConsole.error("未找到 JAR 构建产物，请先执行打包")
                tabbedConsole.info("诊断: pomPath=${service.pomPath}, jarPattern=${service.jarPattern}")
                return
            }

            val jarFile = java.io.File(jarPath)
            val remotePath = "${service.deployPath}/${jarFile.name}"

            tabbedConsole.info("开始上传: ${jarFile.name} -> ${server.host}:${remotePath}")

            thread(name = "ecds-upload-${service.name}") {
                try {
                    tabbedConsole.info("连接服务器 ${server.host}:${server.port} ...")
                    val connected = SshManager.connect(server, settings.getPassword(server.id))
                    if (!connected) {
                        val errorDetail = SshManager.lastError(server)
                        tabbedConsole.error(errorDetail ?: "SSH 连接失败，请检查网络、IP、端口、用户名和密码")
                        return@thread
                    }
                    tabbedConsole.info("SSH 连接成功")

                    val sshClient = SshManager.getClient(server, settings.getPassword(server.id))

                    tabbedConsole.info("创建远程目录: ${service.deployPath}")
                    val mkdirResult = sshClient.ensureRemoteDirectory(service.deployPath)
                    if (!mkdirResult.success) {
                        tabbedConsole.error("创建远程目录失败: ${mkdirResult.stderr}")
                        return@thread
                    }

                    tabbedConsole.info("上传文件中 (${formatBytes(jarFile.length())}) ...")
                    val result = sshClient.uploadFile(jarPath, remotePath)

                    if (result.success) {
                        tabbedConsole.info("上传成功: ${jarFile.name} (${formatBytes(result.bytesTransferred)})")
                    } else {
                        tabbedConsole.error("上传失败: ${result.errorMessage}")
                    }
                } catch (ex: Exception) {
                    tabbedConsole.error("上传异常: ${ex.message}")
                }
            }
        }
    }

    override fun update(e: AnActionEvent) {
        val service = serviceTree.getSelectedService()
        e.presentation.isEnabled = service != null &&
                DeploySettings.getInstance(project).getServerById(service?.serverId ?: "") != null
    }

    private fun formatBytes(bytes: Long): String {
        return when {
            bytes >= 1024 * 1024 * 1024 -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024 * 1024 -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024 -> String.format("%.2f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}

class StartAction(
    private val project: Project,
    private val serviceTree: ServiceTree,
    private val tabbedConsole: TabbedConsole
) : AnAction("启动服务", "远程启动服务", AllIcons.Actions.Execute), DumbAware {

    override fun actionPerformed(e: AnActionEvent) {
        val service = serviceTree.getSelectedService() ?: return
        val settings = DeploySettings.getInstance(project)
        val server = settings.getServerById(service.serverId)

        tabbedConsole.getOrCreateConsole(service.id, service.name)
        tabbedConsole.switchTo(service.id)
        tabbedConsole.clear(service.id)

        if (server == null) {
            tabbedConsole.error("未找到关联的服务器配置，请先配置服务器")
            return
        }

        if (service.startCommand.isBlank()) {
            tabbedConsole.error("未配置启动命令，请在服务配置中设置启动命令（如 startbop.sh）")
            return
        }

        tabbedConsole.info("开始启动服务: ${service.name}")
        tabbedConsole.info("启动命令: ${service.startCommand}")

        thread(name = "ecds-start-${service.name}") {
            try {
                tabbedConsole.info("连接服务器 ${server.host}:${server.port} ...")
                val connected = SshManager.connect(server, settings.getPassword(server.id))
                if (!connected) {
                    val errorDetail = SshManager.lastError(server)
                    tabbedConsole.error(errorDetail ?: "SSH 连接失败，请检查网络、IP、端口、用户名和密码")
                    return@thread
                }
                tabbedConsole.info("SSH 连接成功")

                val sshClient = SshManager.getClient(server, settings.getPassword(server.id))

                val startWorkingDir = service.deployPath.substringBeforeLast("/")
                tabbedConsole.info("执行启动命令 (工作目录: $startWorkingDir) ...")
                tabbedConsole.info("服务已启动，正在输出日志...")
                val result = sshClient.executeCommand(
                    service.startCommand,
                    timeoutSeconds = 0,
                    workingDir = startWorkingDir,
                    onStdoutLine = { tabbedConsole.println(it) },
                    onStderrLine = { tabbedConsole.error(it) }
                )

                if (result.success) {
                    tabbedConsole.info("启动命令执行成功 (exitCode=${result.exitCode})")
                } else {
                    tabbedConsole.error("启动命令执行失败 (exitCode=${result.exitCode})")
                }
            } catch (ex: Exception) {
                tabbedConsole.error("启动异常: ${ex.message}")
            }
        }
    }

    override fun update(e: AnActionEvent) {
        val service = serviceTree.getSelectedService()
        e.presentation.isEnabled = service != null &&
                service.isBackend &&
                service.startCommand.isNotBlank() &&
                DeploySettings.getInstance(project).getServerById(service?.serverId ?: "") != null
    }
}

class StopAction(
    private val project: Project,
    private val serviceTree: ServiceTree,
    private val tabbedConsole: TabbedConsole
) : AnAction("停止服务", "远程停止服务", AllIcons.Actions.Suspend), DumbAware {

    override fun actionPerformed(e: AnActionEvent) {
        val service = serviceTree.getSelectedService() ?: return
        val settings = DeploySettings.getInstance(project)
        val server = settings.getServerById(service.serverId)

        tabbedConsole.getOrCreateConsole(service.id, service.name)
        tabbedConsole.switchTo(service.id)
        tabbedConsole.clear(service.id)

        if (server == null) {
            tabbedConsole.error("未找到关联的服务器配置，请先配置服务器")
            return
        }

        if (service.stopScript.isBlank()) {
            tabbedConsole.error("未配置停止脚本，请在服务配置中设置停止脚本（如 stopbop.sh 或 pkill -f bop）")
            return
        }

        tabbedConsole.info("开始停止服务: ${service.name}")
        tabbedConsole.info("停止脚本: ${service.stopScript}")

        thread(name = "ecds-stop-${service.name}") {
            try {
                tabbedConsole.info("连接服务器 ${server.host}:${server.port} ...")
                val connected = SshManager.connect(server, settings.getPassword(server.id))
                if (!connected) {
                    val errorDetail = SshManager.lastError(server)
                    tabbedConsole.error(errorDetail ?: "SSH 连接失败，请检查网络、IP、端口、用户名和密码")
                    return@thread
                }
                tabbedConsole.info("SSH 连接成功")

                val sshClient = SshManager.getClient(server, settings.getPassword(server.id))

                val stopWorkingDir = service.deployPath.substringBeforeLast("/")
                tabbedConsole.info("执行停止脚本 (工作目录: $stopWorkingDir) ...")
                val result = sshClient.executeCommand(
                    service.stopScript,
                    timeoutSeconds = 30,
                    workingDir = stopWorkingDir,
                    onStdoutLine = { tabbedConsole.println(it) },
                    onStderrLine = { tabbedConsole.error(it) }
                )

                if (result.success) {
                    tabbedConsole.info("停止脚本执行成功 (exitCode=${result.exitCode})")
                } else {
                    tabbedConsole.error("停止脚本执行失败 (exitCode=${result.exitCode})")
                }
            } catch (ex: Exception) {
                tabbedConsole.error("停止异常: ${ex.message}")
            }
        }
    }

    override fun update(e: AnActionEvent) {
        val service = serviceTree.getSelectedService()
        e.presentation.isEnabled = service != null &&
                service.isBackend &&
                service.stopScript.isNotBlank() &&
                DeploySettings.getInstance(project).getServerById(service?.serverId ?: "") != null
    }
}

class DeployAllAction(
    private val project: Project,
    private val serviceTree: ServiceTree,
    private val tabbedConsole: TabbedConsole
) : AnAction("一键发版", "打包 -> 上传 -> 重启", EcdsIcons.Rocket), DumbAware {

    override fun actionPerformed(e: AnActionEvent) {
        val service = serviceTree.getSelectedService() ?: return
        val settings = DeploySettings.getInstance(project)
        val server = settings.getServerById(service.serverId)
        val projectPath = project.basePath

        tabbedConsole.getOrCreateConsole(service.id, service.name)
        tabbedConsole.switchTo(service.id)
        tabbedConsole.clear(service.id)
        tabbedConsole.info("========== 一键发版: ${service.name} ==========")

        if (server == null) {
            tabbedConsole.error("未找到关联的服务器配置，请先配置服务器")
            return
        }

        if (service.isFrontend) {
            // 前端一键发版
            thread(name = "ecds-deploy-all-${service.name}") {
                try {
                    tabbedConsole.info("[1/3] 开始构建前端项目...")
                    val buildResult = FrontendBuildService.build(service) { line ->
                        tabbedConsole.println(line)
                    }
                    if (!buildResult.success) {
                        tabbedConsole.error("[1/3] 构建失败: ${buildResult.errorMessage ?: "exitCode=${buildResult.exitCode}"}")
                        tabbedConsole.info("========== 一键发版中断 ==========")
                        return@thread
                    }
                    tabbedConsole.info("[1/3] 构建成功，产物: ${buildResult.distPath}")

                    val distPath = buildResult.distPath!!
                    val deployService = FrontendDeployService(project)
                    val success = deployService.deploy(
                        service = service,
                        server = server,
                        password = settings.getPassword(server.id),
                        distPath = distPath,
                        onLog = { tabbedConsole.println(it) }
                    )

                    if (success) {
                        tabbedConsole.info("========== 前端一键发版完成 ==========")
                    } else {
                        tabbedConsole.info("========== 前端一键发版中断 ==========")
                    }
                } catch (ex: Exception) {
                    tabbedConsole.error("前端一键发版异常: ${ex.message}")
                    tabbedConsole.info("========== 一键发版中断 ==========")
                }
            }
        } else {
            // 后端一键发版
            if (projectPath == null) {
                tabbedConsole.error("无法获取项目路径")
                return
            }

            thread(name = "ecds-deploy-all-${service.name}") {
                try {
                    tabbedConsole.info("[1/5] 开始打包...")
                    val buildResult = MavenBuildService(project).build(service.pomPath) { line ->
                        tabbedConsole.println(line)
                    }

                    if (!buildResult.success) {
                        tabbedConsole.error("[1/5] 打包失败: ${buildResult.errorMessage ?: "exitCode=${buildResult.exitCode}"}")
                        tabbedConsole.info("========== 一键发版中断 ==========")
                        return@thread
                    }
                    tabbedConsole.info("[1/5] 打包成功")

                    tabbedConsole.info("[2/5] 连接服务器 ${server.host}:${server.port} ...")
                    val connected = SshManager.connect(server, settings.getPassword(server.id))
                    if (!connected) {
                        val errorDetail = SshManager.lastError(server)
                        tabbedConsole.error("[2/5] SSH 连接失败: ${errorDetail ?: "请检查网络、IP、端口、用户名和密码"}")
                        tabbedConsole.info("========== 一键发版中断 ==========")
                        return@thread
                    }
                    tabbedConsole.info("[2/5] SSH 连接成功")
                    val sshClient = SshManager.getClient(server, settings.getPassword(server.id))

                    if (service.stopScript.isNotBlank()) {
                        tabbedConsole.info("[3/5] 停止服务: ${service.stopScript}")
                        val stopWorkingDir = service.deployPath.substringBeforeLast("/")
                        val stopResult = sshClient.executeCommand(
                            service.stopScript,
                            timeoutSeconds = 30,
                            workingDir = stopWorkingDir,
                            onStdoutLine = { tabbedConsole.println(it) },
                            onStderrLine = { tabbedConsole.error(it) }
                        )
                        if (stopResult.success) {
                            tabbedConsole.info("[3/5] 服务已停止")
                        } else {
                            tabbedConsole.info("[3/5] 停止脚本执行完成 (exitCode=${stopResult.exitCode})，继续部署")
                        }
                    } else {
                        tabbedConsole.info("[3/5] 未配置停止脚本，跳过")
                    }

                    tabbedConsole.info("[4/5] 上传 JAR 构建产物...")
                    val jarPath = buildResult.jarPath
                        ?: MavenBuildService.findJarFile(projectPath, service.pomPath, service.jarPattern)
                    if (jarPath == null) {
                        tabbedConsole.error("[4/5] 未找到 JAR 构建产物")
                        tabbedConsole.info("========== 一键发版中断 ==========")
                        return@thread
                    }

                    val jarFile = java.io.File(jarPath)
                    val remotePath = "${service.deployPath}/${jarFile.name}"
                    tabbedConsole.info("[4/5] 上传: ${jarFile.name} (${formatBytes(jarFile.length())}) -> ${server.host}:${remotePath}")

                    val uploadResult = sshClient.uploadFile(jarPath, remotePath)
                    if (!uploadResult.success) {
                        tabbedConsole.error("[4/5] 上传失败: ${uploadResult.errorMessage}")
                        tabbedConsole.info("========== 一键发版中断 ==========")
                        return@thread
                    }
                    tabbedConsole.info("[4/5] 上传成功 (${formatBytes(uploadResult.bytesTransferred)})")

                    if (service.startCommand.isNotBlank()) {
                        tabbedConsole.info("[5/5] 启动服务: ${service.startCommand}")
                        val startWorkingDir = service.deployPath.substringBeforeLast("/")
                        tabbedConsole.info("服务启动中，正在输出日志...")
                        val startResult = sshClient.executeCommand(
                            service.startCommand,
                            timeoutSeconds = 0,
                            workingDir = startWorkingDir,
                            onStdoutLine = { tabbedConsole.println(it) },
                            onStderrLine = { tabbedConsole.error(it) }
                        )
                        if (startResult.success) {
                            tabbedConsole.info("[5/5] 服务启动成功 (exitCode=${startResult.exitCode})")
                        } else {
                            tabbedConsole.error("[5/5] 服务启动失败 (exitCode=${startResult.exitCode})")
                        }
                    } else {
                        tabbedConsole.info("[5/5] 未配置启动命令，跳过")
                    }

                    tabbedConsole.info("========== 一键发版完成 ==========")
                } catch (ex: Exception) {
                    tabbedConsole.error("一键发版异常: ${ex.message}")
                    tabbedConsole.info("========== 一键发版中断 ==========")
                }
            }
        }
    }

    override fun update(e: AnActionEvent) {
        val service = serviceTree.getSelectedService()
        e.presentation.isEnabled = service != null && !service.isFrontend
    }

    private fun formatBytes(bytes: Long): String {
        return when {
            bytes >= 1024 * 1024 * 1024 -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024 * 1024 -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024 -> String.format("%.2f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
