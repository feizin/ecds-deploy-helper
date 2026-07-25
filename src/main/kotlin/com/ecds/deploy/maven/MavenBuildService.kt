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
            errorMessage = "无法找到可用的 Maven 安装，请检查 IDEA Maven 配置、系统 MAVEN_HOME/M2_HOME 环境变量，或在插件设置中指定 Maven 路径。"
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

        val wellKnownCandidates = listOf(
            File(ideaHome, "plugins/maven/lib/maven3"),
            File(ideaHome, "plugins/maven/lib/maven39"),
            File(ideaHome, "plugins/maven/lib/maven311"),
            File(ideaHome, "plugins/maven/lib/maven36"),
            File(ideaHome, "plugins/maven/lib/maven35"),
            File(ideaHome, "plugins/maven"),
            File(ideaHome, "lib/maven3")
        )

        wellKnownCandidates
            .firstOrNull { it.exists() && it.isDirectory && isMavenExecutable(it.absolutePath) }
            ?.let { return it.absolutePath }

        // Fallback: scan plugins/maven/lib for any maven* directory and pick the latest one
        return File(ideaHome, "plugins/maven/lib").listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("maven", ignoreCase = true) }
            ?.maxByOrNull { it.name }
            ?.takeIf { isMavenExecutable(it.absolutePath) }
            ?.absolutePath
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
    }
}
