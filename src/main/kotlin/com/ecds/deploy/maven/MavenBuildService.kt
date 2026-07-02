package com.ecds.deploy.maven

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

        val mvnPath = getIdeaMavenHome() ?: return BuildResult(
            success = false,
            exitCode = -1,
            output = "",
            errorMessage = "无法获取 IDEA 配置的 Maven 路径，请先在 IDEA 中配置 Maven"
        )

        val mvnBin = File(mvnPath, "bin${File.separator}mvn${if (isWindows()) ".cmd" else ""}").absolutePath
        val fullCommand = "$mvnBin -f $pomPath clean package -DskipTests -Dstyle.color=never"

        onLog("执行命令: $fullCommand")
        onLog("工作目录: $projectPath")

        return try {
            val processBuilder = ProcessBuilder(fullCommand.split(" "))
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

    private fun getIdeaMavenHome(): String? {
        return try {
            val manager = MavenProjectsManager.getInstance(project)
            val mavenHome = manager.getGeneralSettings().mavenHome
            if (!mavenHome.isNullOrBlank()) {
                val resolved = resolveMavenHome(mavenHome)
                if (resolved != null && isMavenExecutable(resolved)) {
                    return resolved
                }
            }

            val systemMaven = System.getenv("MAVEN_HOME") ?: System.getenv("M2_HOME")
            if (!systemMaven.isNullOrBlank()) {
                val resolved = resolveMavenHome(systemMaven)
                if (resolved != null && isMavenExecutable(resolved)) {
                    return resolved
                }
            }

            findBundledMaven()
        } catch (e: Throwable) {
            System.getenv("MAVEN_HOME") ?: System.getenv("M2_HOME") ?: findBundledMaven()
        }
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

    private fun resolveMavenHome(mavenHome: String): String? {
        val file = File(mavenHome)
        return when {
            file.exists() && file.isDirectory -> mavenHome
            mavenHome.startsWith("Bundled") -> findBundledMaven()
            else -> null
        }
    }

    private fun findBundledMaven(): String? {
        val ideaHome = System.getProperty("idea.home.path")
            ?: System.getenv("IDEA_HOME")
            ?: return null

        val bundledMaven = File(ideaHome, "plugins/maven/lib/maven3")
        return if (bundledMaven.exists()) bundledMaven.absolutePath else null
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