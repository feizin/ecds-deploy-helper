package com.ecds.deploy.maven

import com.ecds.deploy.config.DeploySettings
import com.intellij.openapi.project.Project
import com.intellij.openapi.projectRoots.ProjectJdkTable
import com.intellij.openapi.roots.ProjectRootManager
import org.jetbrains.idea.maven.project.MavenProjectsManager
import java.io.File

class MavenBuildService(private val project: Project) {

    fun build(pomPath: String = "pom.xml", onLog: (String) -> Unit = {}): BuildResult {
        val projectPath = project.basePath ?: return BuildResult(
            success = false,
            exitCode = -1,
            output = "",
            errorMessage = "无法获取项目路径"
        )

        val mavenConfig = DeploySettings.getInstance(project).getMavenConfig()
        val mvnPath = resolveMavenHome(mavenConfig) ?: return BuildResult(
            success = false,
            exitCode = -1,
            output = "",
            errorMessage = buildMavenNotFoundMessage(mavenConfig)
        )

        val mvnBin = File(mvnPath, "bin${File.separator}mvn${if (isWindows()) ".cmd" else ""}").absolutePath
        val commandArgs = buildList {
            add(mvnBin)
            add("-f")
            add(pomPath)
            addAll(mavenConfig.defaultCommand.split(Regex("\\s+")).filter { it.isNotBlank() })
            add("-Dstyle.color=never")
        }

        onLog("执行命令: ${commandArgs.joinToString(" ")}")
        onLog("工作目录: $projectPath")

        return try {
            val processBuilder = ProcessBuilder(commandArgs)
                .directory(File(projectPath))
                .redirectErrorStream(true)

            val projectJdk = getProjectJdkPath()
            if (projectJdk != null) {
                processBuilder.environment()["JAVA_HOME"] = projectJdk
                onLog("使用项目 JDK: $projectJdk")
            }

            val process = processBuilder.start()
            val output = StringBuilder()
            var builtJarPath: String? = null

            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val cleanLine = stripAnsi(line)
                    output.appendLine(cleanLine)
                    onLog(cleanLine)

                    // Parse Maven "Building jar:" output for exact artifact path
                    if (cleanLine.contains("Building jar:") && builtJarPath == null) {
                        builtJarPath = cleanLine.substringAfter("Building jar:").trim()
                    }
                }
            }

            val exitCode = process.waitFor()
            val outputText = output.toString()
            val success = exitCode == 0

            // Prefer path parsed from Maven log, fallback to scanning target directories
            val jarPath = if (success) {
                builtJarPath?.takeIf { File(it).exists() }
                    ?: findJarFile(projectPath, pomPath)
            } else null

            BuildResult(
                success = success,
                exitCode = exitCode,
                output = outputText,
                jarPath = jarPath,
                errorMessage = if (!success) "构建失败，exitCode=$exitCode" else null
            )
        } catch (e: Exception) {
            val errorMsg = e.message ?: "未知错误"
            onLog("错误: $errorMsg")
            BuildResult(
                success = false,
                exitCode = -1,
                output = "",
                errorMessage = errorMsg
            )
        }
    }

    private fun resolveMavenHome(mavenConfig: com.ecds.deploy.config.MavenConfig): String? {
        return try {
            // 1. Plugin-specific Maven home (highest priority)
            mavenConfig.mavenHome?.trim()?.takeIf { it.isNotBlank() }
                ?.let { findValidMavenHome(it) }
                ?.let { return it }

            // 2. IDEA Maven settings
            val manager = MavenProjectsManager.getInstance(project)
            val ideaMavenHome = manager.getGeneralSettings().mavenHome?.trim()?.takeIf { it.isNotBlank() }
            ideaMavenHome?.let { findValidMavenHome(it) }?.let { return it }

            // 3. System environment variables
            val systemMaven = System.getenv("MAVEN_HOME")?.trim()?.takeIf { it.isNotBlank() }
                ?: System.getenv("M2_HOME")?.trim()?.takeIf { it.isNotBlank() }
            systemMaven?.let { findValidMavenHome(it) }?.let { return it }

            // 4. Bundled Maven bundled with IDE
            findBundledMaven()
        } catch (e: Throwable) {
            // On exception, still try to find a valid Maven home
            findBundledMaven()?.takeIf { isMavenExecutable(it) }
                ?: System.getenv("MAVEN_HOME")?.let { findValidMavenHome(it) }
                ?: System.getenv("M2_HOME")?.let { findValidMavenHome(it) }
        }
    }

    private fun findValidMavenHome(path: String): String? {
        val resolved = resolveMavenHomePath(path) ?: return null
        return if (isMavenExecutable(resolved)) resolved else null
    }

    private fun resolveMavenHomePath(mavenHome: String): String? {
        val expanded = expandTilde(mavenHome)
        return when {
            expanded.equals("Use Maven wrapper", ignoreCase = true) -> null
            expanded.startsWith("Bundled", ignoreCase = true) -> findBundledMaven()
            expanded.contains("已捆绑", ignoreCase = true) -> findBundledMaven()
            else -> {
                val file = File(expanded)
                when {
                    file.isAbsolute && file.exists() && file.isDirectory -> expanded
                    !file.isAbsolute -> project.basePath?.let { File(it, expanded) }
                        ?.takeIf { it.exists() && it.isDirectory }?.absolutePath
                    else -> null
                }
            }
        }
    }

    private fun expandTilde(path: String): String {
        if (!path.startsWith("~")) return path
        val userHome = System.getProperty("user.home") ?: return path
        return userHome + path.substring(1)
    }

    private fun isMavenExecutable(mavenHome: String): Boolean {
        val mvnFile = File(mavenHome, "bin${File.separator}mvn${if (isWindows()) ".cmd" else ""}")
        return mvnFile.exists() && mvnFile.canExecute()
    }

    private fun getProjectJdkPath(): String? {
        return try {
            ProjectRootManager.getInstance(project).projectSdk?.homePath
                ?: ProjectJdkTable.getInstance().allJdks.firstOrNull()?.homePath
        } catch (e: Exception) {
            null
        }
    }

    private fun findBundledMaven(): String? {
        val ideaHome = System.getProperty("idea.home.path")
            ?: System.getenv("IDEA_HOME")
            ?: return null

        val isMacOs = System.getProperty("os.name").lowercase().contains("mac")
        val contentsPrefix = if (isMacOs) "Contents/" else ""

        val wellKnownCandidates = listOf(
            File(ideaHome, "${contentsPrefix}plugins/maven/lib/maven3"),
            File(ideaHome, "${contentsPrefix}plugins/maven/lib/maven39"),
            File(ideaHome, "${contentsPrefix}plugins/maven/lib/maven311"),
            File(ideaHome, "${contentsPrefix}plugins/maven/lib/maven36"),
            File(ideaHome, "${contentsPrefix}plugins/maven/lib/maven35"),
            File(ideaHome, "${contentsPrefix}plugins/maven"),
            File(ideaHome, "${contentsPrefix}lib/maven3")
        )

        wellKnownCandidates
            .firstOrNull { it.exists() && it.isDirectory && isMavenExecutable(it.absolutePath) }
            ?.let { return it.absolutePath }

        val libDir = File(ideaHome, "${contentsPrefix}plugins/maven/lib")
        if (libDir.exists() && libDir.isDirectory) {
            return libDir.listFiles()
                ?.filter { it.isDirectory && it.name.startsWith("maven", ignoreCase = true) }
                ?.maxByOrNull { it.name }
                ?.takeIf { isMavenExecutable(it.absolutePath) }
                ?.absolutePath
        }

        return null
    }

    private fun isWindows(): Boolean {
        return System.getProperty("os.name").lowercase().contains("win")
    }

    private fun stripAnsi(text: String): String {
        return ANSI_PATTERN.replace(text, "")
    }

    companion object {
        private val ANSI_PATTERN = Regex("""\x1B\[[;\d]*m""")

        /**
         * Find the most likely main JAR artifact in the target directory.
         * Also scans submodule target/ directories when building from a multi-module root.
         *
         * @param projectPath The project base path
         * @param pomPath     The pom.xml path (relative or absolute)
         * @param jarPattern  Optional pattern to filter JAR files (default "*.jar")
         * @return Absolute path to the largest matching JAR, or null if not found
         */
        @JvmStatic
        fun findJarFile(projectPath: String, pomPath: String, jarPattern: String = "*.jar"): String? {
            val pomFile = if (File(pomPath).isAbsolute) File(pomPath) else File(projectPath, pomPath)
            val moduleDir = pomFile.parentFile ?: File(projectPath)
            val targetDir = File(moduleDir, "target")

            // 1. Try the module's own target directory first
            findJarInDir(targetDir, jarPattern)?.let { return it }

            // 2. For multi-module root builds, scan immediate submodules' target/ dirs
            moduleDir.listFiles { it.isDirectory }?.forEach { subDir ->
                findJarInDir(File(subDir, "target"), jarPattern)?.let { return it }
            }

            return null
        }

        private fun findJarInDir(targetDir: File, jarPattern: String): String? {
            if (!targetDir.exists() || !targetDir.isDirectory) {
                return null
            }

            val jars = targetDir.listFiles { file ->
                file.extension == "jar" &&
                        !file.name.endsWith("-sources.jar") &&
                        !file.name.endsWith("-javadoc.jar") &&
                        !file.name.startsWith("original-") &&
                        matchesPattern(file.name, jarPattern)
            } ?: emptyArray()

            return jars.maxByOrNull { it.length() }?.absolutePath
        }

        private fun matchesPattern(fileName: String, pattern: String): Boolean {
            return when {
                pattern == "*.jar" -> true
                pattern.endsWith(".jar") && !pattern.contains("*") -> fileName == pattern
                pattern.contains("*") -> {
                    val regex = pattern.replace(".", "\\.").replace("*", ".*").toRegex()
                    regex.matches(fileName)
                }
                else -> fileName.contains(pattern)
            }
        }

        /**
         * 构建详细的 Maven 未找到错误信息
         */
        fun buildMavenNotFoundMessage(mavenConfig: com.ecds.deploy.config.MavenConfig): String {
            val sb = StringBuilder()
            sb.appendLine("❌ 无法找到可用的 Maven 安装")
            sb.appendLine()
            sb.appendLine("已尝试以下途径：")
            sb.appendLine()

            // 1. 插件配置
            val pluginMaven = mavenConfig.mavenHome?.trim()?.takeIf { it.isNotBlank() }
            if (pluginMaven != null) {
                sb.appendLine("1️⃣ 插件配置的 Maven: $pluginMaven")
                sb.appendLine("   状态: 路径无效或 mvn 可执行文件不存在")
            } else {
                sb.appendLine("1️⃣ 插件配置的 Maven: 未配置")
            }
            sb.appendLine()

            // 2. IDEA 设置
            sb.appendLine("2️⃣ IDEA 设置中的 Maven: 未检测到或路径无效")
            sb.appendLine("   查看位置: Settings → Build, Execution, Deployment → Build Tools → Maven")
            sb.appendLine()

            // 3. 环境变量
            val mavenHome = System.getenv("MAVEN_HOME")
            val m2Home = System.getenv("M2_HOME")
            if (mavenHome != null || m2Home != null) {
                sb.appendLine("3️⃣ 系统环境变量:")
                if (mavenHome != null) sb.appendLine("   MAVEN_HOME = $mavenHome")
                if (m2Home != null) sb.appendLine("   M2_HOME = $m2Home")
                sb.appendLine("   状态: 路径无效或 mvn 可执行文件不存在")
            } else {
                sb.appendLine("3️⃣ 系统环境变量: 未设置 MAVEN_HOME 或 M2_HOME")
            }
            sb.appendLine()

            // 4. 捆绑 Maven
            val ideaHome = System.getProperty("idea.home.path") ?: System.getenv("IDEA_HOME")
            sb.appendLine("4️⃣ IDEA 捆绑的 Maven:")
            if (ideaHome != null) {
                sb.appendLine("   IDEA Home: $ideaHome")
                sb.appendLine("   状态: 未在常见位置找到有效的 Maven 安装")
            } else {
                sb.appendLine("   状态: 无法确定 IDEA 安装路径")
            }
            sb.appendLine()

            sb.appendLine("💡 建议解决方案：")
            sb.appendLine()
            sb.appendLine("方案 A: 在插件设置中指定 Maven 路径")
            sb.appendLine("   - 打开插件设置")
            sb.appendLine("   - 填写 Maven Home 路径")
            sb.appendLine("   - 示例: /opt/homebrew/Cellar/maven/3.9.6/libexec")
            sb.appendLine()
            sb.appendLine("方案 B: 在 IDEA 设置中配置 Maven")
            sb.appendLine("   - Settings → Build, Execution, Deployment → Build Tools → Maven")
            sb.appendLine("   - 设置 Maven home path")
            sb.appendLine()
            sb.appendLine("方案 C: 安装 Maven (如果尚未安装)")
            sb.appendLine("   - Homebrew: brew install maven")
            sb.appendLine("   - 或从官网下载: https://maven.apache.org/download.cgi")
            sb.appendLine()
            sb.appendLine("方案 D: 设置环境变量")
            sb.appendLine("   - 在 ~/.zshrc 中添加:")
            sb.appendLine("     export MAVEN_HOME=/path/to/maven")
            sb.appendLine("     export PATH=\$MAVEN_HOME/bin:\$PATH")
            sb.appendLine("   - 然后执行: source ~/.zshrc")

            return sb.toString()
        }
    }
}