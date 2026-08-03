package com.ecds.deploy.frontend

import com.ecds.deploy.MyBundle
import com.ecds.deploy.config.PackageManager
import com.ecds.deploy.config.ServiceConfig
import java.io.BufferedReader
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 前端构建服务
 *
 * 负责检测 Node.js 环境和包管理器，执行前端项目的构建命令。
 * 支持 npm、yarn、pnpm 三种包管理器，自动检测项目使用的包管理器类型。
 */
object FrontendBuildService {

    private const val BUILD_TIMEOUT_MINUTES = 10L

    /** webpack dev server 默认占用的端口 */
    private const val WEBPACK_DEV_SERVER_PORT = 8888

    /** webpack progress 日志中，每变化多少百分比输出一次 */
    private const val PROGRESS_LOG_INTERVAL = 10

    /**
     * 构建前端项目
     *
     * 如果首次构建因端口占用失败（EADDRINUSE），自动清理端口后重试一次。
     *
     * @param service 前端服务配置
     * @param onLog 日志输出回调
     * @return 构建结果
     */
    fun build(service: ServiceConfig, onLog: (String) -> Unit): FrontendBuildResult {
        // 首次构建
        val result = doBuild(service, onLog)

        // 如果因端口占用失败，清理端口后重试一次
        if (!result.success && isPortInUseError(result.output)) {
            onLog("检测到端口占用，清理后重试...")
            killNodeOnPort(WEBPACK_DEV_SERVER_PORT)
            waitForPortFree(WEBPACK_DEV_SERVER_PORT)
            return doBuild(service, onLog)
        }

        return result
    }

    /**
     * 执行一次构建
     */
    private fun doBuild(service: ServiceConfig, onLog: (String) -> Unit): FrontendBuildResult {
        val projectDir = File(service.projectPath)
        if (!projectDir.exists() || !projectDir.isDirectory) {
            return FrontendBuildResult(
                success = false,
                exitCode = -1,
                output = "",
                errorMessage = MyBundle.message("frontend.build.error.project.not.found", service.projectPath)
            )
        }

        val serviceName = service.name
        onLog(MyBundle.message("frontend.build.detecting.service", serviceName))

        val nodePath = resolveNodePath(service)
        if (nodePath == null) {
            return FrontendBuildResult(
                success = false,
                exitCode = -1,
                output = "",
                errorMessage = MyBundle.message("frontend.build.error.node.not.found")
            )
        }
        onLog(MyBundle.message("frontend.build.using.node", nodePath))

        val packageManager = detectPackageManager(service, projectDir)
        onLog(MyBundle.message("frontend.build.using.manager", packageManager.command))

        if (!isPackageManagerAvailable(packageManager, nodePath, projectDir)) {
            return FrontendBuildResult(
                success = false,
                exitCode = -1,
                output = "",
                errorMessage = MyBundle.message("frontend.build.error.npm.not.found")
            )
        }

        val buildCommand = service.buildCommand.ifBlank { packageManager.defaultBuildCommand }
        val commandParts = buildCommand.split("\\s+".toRegex())
        onLog(MyBundle.message("frontend.build.running", buildCommand))
        onLog(MyBundle.message("frontend.build.working.dir", projectDir.absolutePath))

        val startTime = System.currentTimeMillis()

        val processBuilder = buildProcessBuilder(commandParts, nodePath, projectDir)
        val process = processBuilder.start()

        val outputBuilder = StringBuilder()
        val reader = process.inputStream.bufferedReader()
        val errorReader = process.errorStream.bufferedReader()

        val outputThread = Thread { readStream(reader, onLog, outputBuilder) }
        val errorThread = Thread { readStream(errorReader, onLog, outputBuilder) }
        outputThread.start()
        errorThread.start()

        val finished = try {
            process.waitFor(BUILD_TIMEOUT_MINUTES, TimeUnit.MINUTES)
        } catch (_: InterruptedException) {
            false
        }

        outputThread.join(5000)
        errorThread.join(5000)

        // 构建结束后，立即清理整个进程树和端口
        process.destroyForcibly()
        killNodeOnPort(WEBPACK_DEV_SERVER_PORT)

        val duration = System.currentTimeMillis() - startTime
        val durationStr = formatDuration(duration)

        return when {
            !finished -> FrontendBuildResult(
                success = false,
                exitCode = -1,
                output = outputBuilder.toString(),
                errorMessage = MyBundle.message("frontend.build.error.timeout")
            )

            process.exitValue() == 0 -> {
                val distPath = resolveDistPath(service, projectDir)
                if (distPath == null) {
                    onLog(MyBundle.message("frontend.build.failed.no.jar"))
                    FrontendBuildResult(
                        success = false,
                        exitCode = 0,
                        output = outputBuilder.toString(),
                        errorMessage = MyBundle.message("frontend.build.failed.no.jar")
                    )
                } else {
                    onLog(MyBundle.message("frontend.build.success.with.time", distPath, durationStr))
                    FrontendBuildResult(
                        success = true,
                        exitCode = 0,
                        output = outputBuilder.toString(),
                        distPath = distPath
                    )
                }
            }

            else -> {
                val exitCode = process.exitValue()
                FrontendBuildResult(
                    success = false,
                    exitCode = exitCode,
                    output = outputBuilder.toString(),
                    errorMessage = MyBundle.message("frontend.build.failed", exitCode)
                )
            }
        }
    }

    /**
     * 检查构建输出是否包含端口占用错误
     */
    private fun isPortInUseError(output: String): Boolean {
        return output.contains("EADDRINUSE") || output.contains("address already in use")
    }

    /**
     * 终止占用指定端口的 node 进程
     */
    private fun killNodeOnPort(port: Int) {
        try {
            if (isWindows()) {
                ProcessBuilder(
                    "cmd", "/c",
                    "for /f \"tokens=5\" %a in ('netstat -aon ^| findstr :$port ^| findstr LISTENING') " +
                        "do taskkill /F /PID %a"
                ).redirectErrorStream(true).start().waitFor(5, TimeUnit.SECONDS)
            } else {
                val cmd = "for pid in \$(lsof -ti tcp:$port -sTCP:LISTEN 2>/dev/null); do " +
                    "if ps -p \$pid -o comm= 2>/dev/null | grep -q node; then " +
                    "kill -9 \$pid 2>/dev/null; fi; done"
                ProcessBuilder("sh", "-c", cmd)
                    .redirectErrorStream(true).start().waitFor(5, TimeUnit.SECONDS)
            }
        } catch (_: Exception) {}
    }

    /**
     * 等待端口释放（最多 2 秒）
     */
    private fun waitForPortFree(port: Int) {
        if (isWindows()) return
        try {
            for (i in 1..10) {
                Thread.sleep(200)
                val checkCmd = "lsof -ti tcp:$port -sTCP:LISTEN 2>/dev/null"
                val checkProcess = ProcessBuilder("sh", "-c", checkCmd)
                    .redirectErrorStream(true).start()
                val output = checkProcess.inputStream.bufferedReader().readText().trim()
                checkProcess.waitFor(2, TimeUnit.SECONDS)
                if (output.isBlank()) return
            }
        } catch (_: Exception) {}
    }

    /**
     * 解析 Node.js 路径
     */
    private fun resolveNodePath(service: ServiceConfig): String? {
        val serviceNodePath = service.nodePath
        if (!serviceNodePath.isNullOrBlank() && isValidNodePath(serviceNodePath)) {
            return serviceNodePath
        }

        val commonPaths = getCommonNodePaths()
        for (path in commonPaths) {
            if (isValidNodePath(path)) {
                return path
            }
        }

        val pathNode = findInPath("node")
        if (pathNode != null && isValidNodePath(pathNode)) {
            return pathNode
        }

        if (!isWindows()) {
            try {
                val proc = ProcessBuilder("/usr/bin/env", "which", "node")
                    .redirectErrorStream(true)
                    .start()
                val output = proc.inputStream.bufferedReader().readText().trim()
                if (proc.waitFor(5, TimeUnit.SECONDS) && output.isNotBlank() && isValidNodePath(output)) {
                    return output
                }
            } catch (_: Exception) { }
        }

        return null
    }

    /**
     * 检测包管理器
     */
    private fun detectPackageManager(service: ServiceConfig, projectDir: File): PackageManager {
        val serviceManager = service.packageManager
        if (serviceManager != PackageManager.AUTO) {
            return serviceManager
        }
        return detectByLockFile(projectDir)
    }

    /**
     * 通过锁文件检测包管理器
     */
    private fun detectByLockFile(projectDir: File): PackageManager {
        return when {
            File(projectDir, "pnpm-lock.yaml").exists() -> PackageManager.PNPM
            File(projectDir, "yarn.lock").exists() -> PackageManager.YARN
            File(projectDir, "package-lock.json").exists() -> PackageManager.NPM
            else -> PackageManager.NPM
        }
    }

    /**
     * 检查包管理器是否可用
     */
    private fun isPackageManagerAvailable(manager: PackageManager, nodePath: String, projectDir: File): Boolean {
        val nodeDir = File(nodePath).parent
        val command = when (manager) {
            PackageManager.YARN -> "yarn"
            PackageManager.PNPM -> "pnpm"
            else -> "npm"
        }

        val globalCheck = findInPath(command)
        if (globalCheck != null) return true

        val nodeDirCommand = File(nodeDir, command)
        if (nodeDirCommand.exists() && nodeDirCommand.canExecute()) return true

        if (!isWindows()) {
            val nvmPath = getNvmPath()
            if (nvmPath != null) {
                val nvmCommand = File("$nvmPath/bin/$command")
                if (nvmCommand.exists() && nvmCommand.canExecute()) return true
            }
        }

        if (manager == PackageManager.NPM) {
            return true
        }

        return false
    }

    /**
     * 构建 ProcessBuilder
     */
    private fun buildProcessBuilder(
        commandParts: List<String>,
        nodePath: String,
        projectDir: File
    ): ProcessBuilder {
        val nodeDir = File(nodePath).parent
        val shellCommand = commandParts.joinToString(" ") { part ->
            if (part.contains(" ") || part.contains("\"") || part.contains("'")) {
                "\"${part.replace("\"", "\\\"")}\""
            } else {
                part
            }
        }

        val fullCommand = listOf("sh", "-c", "export PATH=\"$nodeDir:\$PATH\" && $shellCommand")
        val pb = ProcessBuilder(fullCommand)
        pb.directory(projectDir)
        pb.redirectErrorStream(false)

        val env = pb.environment()
        val currentPath = env["PATH"] ?: ""
        env["PATH"] = "$nodeDir:$currentPath"

        val nodeModulesDir = File(projectDir, "node_modules")
        if (nodeModulesDir.exists()) {
            env["NODE_PATH"] = nodeModulesDir.absolutePath
        }

        if (!isWindows()) {
            try {
                val userPath = getMacUserPath()
                if (userPath != null) {
                    env["PATH"] = "$nodeDir:$userPath"
                }
            } catch (_: Exception) {}
        }

        return pb
    }

    /**
     * 获取 macOS 用户 PATH
     */
    private fun getMacUserPath(): String? {
        return try {
            val proc = ProcessBuilder("bash", "-l", "-c", "echo \$PATH")
                .redirectErrorStream(true)
                .start()
            val path = proc.inputStream.bufferedReader().readText().trim()
            if (proc.waitFor(5, TimeUnit.SECONDS) && path.isNotBlank()) path else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 读取输出流
     *
     * 对 webpack progress 日志进行过滤，只在百分比跨越 PROGRESS_LOG_INTERVAL 整数倍时输出，
     * 避免海量逐行进度刷屏。其他日志原样输出。
     */
    private fun readStream(reader: BufferedReader, onLog: (String) -> Unit, outputBuilder: StringBuilder) {
        var lastReportedPercent = -1
        try {
            reader.lineSequence().forEach { line ->
                outputBuilder.appendLine(line)

                val percent = extractWebpackProgressPercent(line)
                if (percent >= 0) {
                    // webpack progress 行：只在跨越整数倍阈值时输出
                    val threshold = (percent / PROGRESS_LOG_INTERVAL) * PROGRESS_LOG_INTERVAL
                    if (threshold > lastReportedPercent) {
                        lastReportedPercent = threshold
                        onLog(line)
                    }
                } else {
                    // 非 progress 行：原样输出
                    onLog(line)
                }
            }
        } catch (_: Exception) {}
    }

    /**
     * 从 webpack progress 日志行中提取百分比
     *
     * 匹配格式：[webpack.Progress] XX% ...
     * 返回 -1 表示不是 progress 行
     */
    private fun extractWebpackProgressPercent(line: String): Int {
        if (!line.contains("[webpack.Progress]")) return -1
        val match = Regex("""\s(\d+)%\s""").find(line) ?: return -1
        return match.groupValues[1].toIntOrNull() ?: -1
    }

    /**
     * 解析构建产物路径
     */
    private fun resolveDistPath(service: ServiceConfig, projectDir: File): String? {
        val outputDir = service.outputDir.ifBlank { "dist" }
        val distDir = File(projectDir, outputDir)
        return if (distDir.exists() && distDir.isDirectory) distDir.absolutePath else null
    }

    /**
     * 格式化持续时间
     */
    private fun formatDuration(duration: Long): String {
        val seconds = duration / 1000
        return when {
            seconds < 60 -> "${seconds}秒"
            else -> "${seconds / 60}分${seconds % 60}秒"
        }
    }

    /**
     * 获取常见 Node.js 安装路径
     */
    private fun getCommonNodePaths(): List<String> {
        val paths = mutableListOf<String>()

        if (isWindows()) {
            val appData = System.getenv("APPDATA") ?: return paths
            paths.add("$appData\\nvm\\node.exe")
            paths.add("C:\\Program Files\\nodejs\\node.exe")
        } else {
            val userHome = System.getProperty("user.home")
            val nvmPath = getNvmPath()
            if (nvmPath != null) {
                paths.add("$nvmPath/bin/node")
            }
            paths.add("$userHome/.local/share/fnm/node-versions/*/installation/bin/node")
            paths.add("/usr/local/bin/node")
            paths.add("/opt/homebrew/bin/node")
            paths.add("$userHome/.volta/bin/node")
            paths.add("/usr/local/n/versions/node/*/bin/node")
            paths.add("/usr/bin/node")
            paths.add("/usr/local/bin/node")
        }

        return paths
    }

    /**
     * 获取 nvm 路径
     */
    private fun getNvmPath(): String? {
        val userHome = System.getProperty("user.home")
        val nvmDir = System.getenv("NVM_DIR") ?: "$userHome/.nvm"

        val nvmrc = File("$nvmDir/alias/default")
        if (nvmrc.exists()) {
            val version = nvmrc.readText().trim()
            if (version.isNotBlank()) {
                return "$nvmDir/versions/node/$version"
            }
        }

        val versionsDir = File("$nvmDir/versions/node")
        if (versionsDir.exists()) {
            val versions = versionsDir.listFiles()?.filter { it.isDirectory }?.sortedDescending()
            if (!versions.isNullOrEmpty()) {
                return versions.first().absolutePath
            }
        }

        return null
    }

    /**
     * 在 PATH 中查找命令
     */
    private fun findInPath(command: String): String? {
        val pathDirs = System.getenv("PATH")?.split(File.pathSeparator) ?: return null
        for (dir in pathDirs) {
            val file = File(dir, if (isWindows()) "$command.exe" else command)
            if (file.exists() && file.canExecute()) {
                return file.absolutePath
            }
        }
        return null
    }

    /**
     * 验证 Node.js 路径是否有效
     */
    private fun isValidNodePath(path: String): Boolean {
        val file = File(path)
        if (!file.exists() || !file.canExecute()) return false

        return try {
            val proc = ProcessBuilder(path, "--version")
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader().readText().trim()
            proc.waitFor(5, TimeUnit.SECONDS) && output.startsWith("v")
        } catch (_: Exception) {
            false
        }
    }

    /**
     * 判断是否为 Windows 系统
     */
    private fun isWindows(): Boolean {
        return System.getProperty("os.name").lowercase().contains("win")
    }
}
