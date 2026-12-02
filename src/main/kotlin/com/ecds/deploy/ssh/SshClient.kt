package com.ecds.deploy.ssh

import com.ecds.deploy.config.ServerConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.sftp.SFTPClient
import net.schmizz.sshj.transport.verification.PromiscuousVerifier
import net.schmizz.sshj.xfer.FileSystemFile
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class SshClient(private val config: ServerConfig, private val password: String = "") {

    private var sshClient: SSHClient? = null

    val isConnected: Boolean
        get() = sshClient?.isConnected == true

    var lastError: String? = null
        private set

    fun connect(): Boolean {
        return try {
            val client = SSHClient()
            client.addHostKeyVerifier(PromiscuousVerifier())

            client.connectTimeout = 10_000
            client.timeout = 30_000

            client.connect(config.host, config.port)

            if (password.isNotEmpty()) {
                client.authPassword(config.username, password)
            } else {
                lastError = "密码为空，请检查服务器配置中是否已填写密码"
                return false
            }

            client.timeout = 0

            sshClient = client
            lastError = null
            true
        } catch (e: Exception) {
            lastError = buildErrorMessage(e)
            e.printStackTrace()
            false
        }
    }

    fun disconnect() {
        try {
            sshClient?.disconnect()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            sshClient = null
        }
    }

    fun executeCommand(
        command: String,
        timeoutSeconds: Long = 60,
        workingDir: String? = null,
        onStdoutLine: ((String) -> Unit)? = null,
        onStderrLine: ((String) -> Unit)? = null
    ): CommandResult {
        val client = sshClient ?: throw IllegalStateException("SSH not connected")
        return try {
            val session = client.startSession()
            val actualCommand = buildRemoteCommand(command, workingDir)
            val cmd = session.exec(actualCommand)

            val stdoutBuffer = StringBuilder()
            val stderrBuffer = StringBuilder()

            val stdoutThread = thread(isDaemon = true) {
                try {
                    cmd.inputStream.bufferedReader().use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            onStdoutLine?.invoke(line)
                            stdoutBuffer.appendLine(line)
                            line = reader.readLine()
                        }
                    }
                } catch (_: Exception) {
                }
            }

            val stderrThread = thread(isDaemon = true) {
                try {
                    cmd.errorStream.bufferedReader().use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            onStderrLine?.invoke(line)
                            stderrBuffer.appendLine(line)
                            line = reader.readLine()
                        }
                    }
                } catch (_: Exception) {
                }
            }

            val completed = try {
                if (timeoutSeconds > 0) {
                    cmd.join(timeoutSeconds, TimeUnit.SECONDS)
                } else {
                    cmd.join()
                }
                true
            } catch (_: Exception) {
                false
            }

            if (completed) {
                stdoutThread.join(5000)
                stderrThread.join(5000)
            }

            session.close()

            CommandResult(
                exitCode = if (completed) (cmd.exitStatus ?: -1) else -1,
                stdout = stdoutBuffer.toString().trimEnd(),
                stderr = stderrBuffer.toString().trimEnd(),
                success = completed && cmd.exitStatus == 0
            )
        } catch (e: Exception) {
            CommandResult(
                exitCode = -1,
                stdout = "",
                stderr = e.message ?: "Unknown error",
                success = false
            )
        }
    }

    /**
     * Ensure remote directory exists, creating it recursively if necessary.
     */
    fun ensureRemoteDirectory(remoteDir: String): CommandResult {
        val client = sshClient ?: throw IllegalStateException("SSH not connected")
        return try {
            client.newSFTPClient().use { sftp ->
                if (ensureRemoteDirectory(sftp, remoteDir)) {
                    CommandResult(0, "", "", true)
                } else {
                    CommandResult(
                        -1,
                        "",
                        "无法创建远程目录 $remoteDir",
                        false
                    )
                }
            }
        } catch (e: Exception) {
            CommandResult(
                -1,
                "",
                e.message ?: "Unknown error creating remote directory",
                false
            )
        }
    }

    private fun ensureRemoteDirectory(sftp: SFTPClient, remoteDir: String): Boolean {
        return try {
            sftp.mkdirs(remoteDir)
            true
        } catch (e: Exception) {
            val result = executeCommand("mkdir -p $remoteDir")
            result.success
        }
    }

    /**
     * Upload local file to remote path via SFTP.
     * Automatically creates remote parent directories if they don't exist.
     */
    fun uploadFile(localPath: String, remotePath: String): UploadResult {
        val client = sshClient ?: return UploadResult(
            success = false,
            errorMessage = "SSH not connected"
        )

        val localFile = File(localPath)
        if (!localFile.exists()) {
            return UploadResult(
                success = false,
                errorMessage = "本地文件不存在: $localPath"
            )
        }

        // Ensure parent directory exists on remote
        val remoteParent = remotePath.substringBeforeLast("/", "/")
        if (remoteParent.isNotBlank() && remoteParent != "/") {
            val mkdirResult = ensureRemoteDirectory(remoteParent)
            if (!mkdirResult.success) {
                return UploadResult(
                    success = false,
                    errorMessage = "创建远程目录失败: ${mkdirResult.stderr}"
                )
            }
        }

        return try {
            client.newSFTPClient().use { sftp ->
                sftp.put(FileSystemFile(localPath), remotePath)
            }
            UploadResult(
                success = true,
                bytesTransferred = localFile.length()
            )
        } catch (e: Exception) {
            UploadResult(
                success = false,
                errorMessage = "上传失败: ${e.message ?: "Unknown error"}"
            )
        }
    }

    /**
     * Recursively upload a local directory to a remote directory via SFTP.
     * Automatically creates remote subdirectories as needed.
     */
    fun uploadDirectory(
        localDir: String,
        remoteDir: String,
        onProgress: ((currentFile: String, uploadedBytes: Long, totalBytes: Long) -> Unit)? = null
    ): UploadResult {
        val client = sshClient ?: return UploadResult(
            success = false,
            errorMessage = "SSH not connected"
        )

        val localDirectory = File(localDir)
        if (!localDirectory.exists() || !localDirectory.isDirectory) {
            return UploadResult(
                success = false,
                errorMessage = "本地目录不存在: $localDir"
            )
        }

        val filesToUpload = localDirectory.walkTopDown()
            .filter { it.isFile }
            .toList()
        if (filesToUpload.isEmpty()) {
            return UploadResult(
                success = false,
                errorMessage = "本地目录为空: $localDir"
            )
        }
        val totalBytes = filesToUpload.sumOf { it.length() }

        return try {
            client.newSFTPClient().use { sftp ->
                val normalizedRemoteDir = remoteDir.trimEnd('/')
                if (!ensureRemoteDirectory(sftp, normalizedRemoteDir)) {
                    return UploadResult(
                        success = false,
                        errorMessage = "创建远程目录失败: $normalizedRemoteDir"
                    )
                }

                var uploadedBytes = 0L
                for (localFile in filesToUpload) {
                    val relativePath = localFile.relativeTo(localDirectory).path
                        .replace(File.separatorChar, '/')
                    val remoteFilePath = "$normalizedRemoteDir/$relativePath"
                    val remoteParent = remoteFilePath.substringBeforeLast("/", "/")
                    if (remoteParent.isNotBlank() && remoteParent != "/") {
                        if (!ensureRemoteDirectory(sftp, remoteParent)) {
                            return UploadResult(
                                success = false,
                                errorMessage = "创建远程目录失败: $remoteParent"
                            )
                        }
                    }
                    sftp.put(FileSystemFile(localFile.absolutePath), remoteFilePath)
                    uploadedBytes += localFile.length()
                    onProgress?.invoke(relativePath, uploadedBytes, totalBytes)
                }
                UploadResult(
                    success = true,
                    bytesTransferred = uploadedBytes
                )
            }
        } catch (e: Exception) {
            UploadResult(
                success = false,
                errorMessage = "目录上传失败: ${e.message ?: "Unknown error"}"
            )
        }
    }

    private fun buildErrorMessage(e: Exception): String {
        val cause = e.cause
        val msg = e.message ?: e.javaClass.simpleName
        return when {
            msg.contains("Auth fail", ignoreCase = true) ||
                    msg.contains("authentication", ignoreCase = true) ||
                    msg.contains("password", ignoreCase = true) ->
                "SSH 认证失败: $msg（请检查用户名和密码）"
            msg.contains("timeout", ignoreCase = true) ||
                    msg.contains("timed out", ignoreCase = true) ->
                "SSH 连接超时: $msg（请检查网络和服务器地址 ${config.host}:${config.port}）"
            msg.contains("refused", ignoreCase = true) ||
                    msg.contains("Connection refused", ignoreCase = true) ->
                "SSH 连接被拒绝: ${config.host}:${config.port}（请检查端口号是否正确，SSH 服务是否已启动）"
            msg.contains("UnknownHost", ignoreCase = true) ||
                    msg.contains("unknown host", ignoreCase = true) ||
                    msg.contains("No route to host", ignoreCase = true) ||
                    msg.contains("Network is unreachable", ignoreCase = true) ->
                "SSH 无法解析或访问主机: ${config.host}（请检查 IP 地址和网络连接）"
            cause?.message?.contains("Auth fail", ignoreCase = true) == true ||
                    cause?.message?.contains("authentication", ignoreCase = true) == true ->
                "SSH 认证失败: ${cause.message}（请检查用户名和密码）"
            else ->
                "SSH 连接失败: $msg"
        }
    }

    data class CommandResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
        val success: Boolean
    )

    data class UploadResult(
        val success: Boolean,
        val bytesTransferred: Long = 0,
        val errorMessage: String? = null
    )
}

private val DIRECT_SH_SCRIPT = Regex("""^([^\s;&|]+\.sh)(?=$|[\s;&|<>])""")

internal fun buildRemoteCommand(command: String, workingDir: String?): String {
    if (workingDir.isNullOrBlank()) return command

    val trimmedCommand = command.trim()
    val scriptCommand = DIRECT_SH_SCRIPT.find(trimmedCommand) != null &&
            !trimmedCommand.startsWith("/") &&
            !trimmedCommand.startsWith("./") &&
            !trimmedCommand.startsWith("~/")
    val resolvedCommand = if (scriptCommand) "sh $trimmedCommand" else trimmedCommand
    return "cd ${shellQuote(workingDir)} && $resolvedCommand"
}

private fun shellQuote(value: String): String {
    return "'" + value.replace("'", "'\"'\"'") + "'"
}
