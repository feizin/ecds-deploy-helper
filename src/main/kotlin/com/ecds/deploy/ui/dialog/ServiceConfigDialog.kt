package com.ecds.deploy.ui.dialog

import com.ecds.deploy.config.DeploySettings
import com.ecds.deploy.config.ServiceConfig
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import org.jetbrains.idea.maven.project.MavenProjectsManager
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.intellij.util.ui.JBUI
import java.io.File
import javax.swing.JComponent
import javax.swing.event.DocumentEvent

class ServiceConfigDialog(
    private val project: Project,
    private val existingConfig: ServiceConfig? = null,
    private val preselectedServerId: String? = null
) : DialogWrapper(true) {

    private val settings = DeploySettings.getInstance(project)
    private val servers = settings.getServers()

    private val mavenProjects = loadMavenProjects()
    private val serverNames = servers.map { it.name }

    private val moduleNames = mavenProjects.map { it.name }
    private val moduleCombo = ComboBox(moduleNames.toTypedArray()).apply {
        if (existingConfig != null) {
            selectedItem = existingConfig.name
        } else if (moduleNames.isNotEmpty()) {
            selectedIndex = 0
        }
    }
    private val serverCombo = ComboBox(serverNames.toTypedArray()).apply {
        if (existingConfig != null) {
            val server = servers.find { it.id == existingConfig.serverId }
            selectedItem = server?.name
        } else if (preselectedServerId != null) {
            val server = servers.find { it.id == preselectedServerId }
            selectedItem = server?.name ?: if (serverNames.isNotEmpty()) serverNames[0] else null
        } else if (serverNames.isNotEmpty()) {
            selectedIndex = 0
        }
    }
    private val deployPathField = JBTextField(existingConfig?.deployPath ?: "").apply {
        emptyText.setText("/app/services/ecds-bop")
        document.addDocumentListener(object : DocumentAdapter() {
            override fun textChanged(e: DocumentEvent) {
                initValidation()
            }
        })
    }
    private val startCommandField = JBTextField(existingConfig?.startCommand ?: "").apply {
        emptyText.setText("startbop.sh")
    }
    private val stopScriptField = JBTextField(existingConfig?.stopScript ?: "").apply {
        emptyText.setText("stopbop.sh")
    }

    var result: ServiceConfig? = null
        private set

    init {
        title = if (existingConfig == null) "新建服务" else "编辑服务"
        init()
        setSize(400, preferredSize.height)
    }

    override fun createCenterPanel(): JComponent {
        if (mavenProjects.isEmpty()) {
            return panel {
                row {
                    label("未检测到 Maven 模块。请确保项目目录下存在 pom.xml，或已在 IDEA 中导入为 Maven 项目。")
                }
            }.apply {
                border = JBUI.Borders.empty(8)
            }
        }

        return panel {
            group("基本信息") {
                row("应用服务") {
                    cell(moduleCombo)
                        .resizableColumn()
                        .align(AlignX.FILL)
                }
                row("服务器") {
                    cell(serverCombo)
                        .resizableColumn()
                        .align(AlignX.FILL)
                }
            }
            group("部署配置") {
                row("部署路径") {
                    cell(deployPathField)
                        .resizableColumn()
                        .align(AlignX.FILL)
                }
            }
            group("运行命令") {
                row("启动命令") {
                    cell(startCommandField)
                        .resizableColumn()
                        .align(AlignX.FILL)
                }
                row("停止脚本") {
                    cell(stopScriptField)
                        .resizableColumn()
                        .align(AlignX.FILL)
                }
            }
        }.apply {
            border = JBUI.Borders.empty(8)
        }
    }

    override fun doValidate(): ValidationInfo? {
        if (mavenProjects.isEmpty()) {
            return ValidationInfo("未识别到 Maven 模块")
        }
        if (moduleCombo.selectedItem == null) {
            return ValidationInfo("请选择 Maven 模块", moduleCombo)
        }
        if (serverCombo.selectedItem == null) {
            return ValidationInfo("请选择服务器", serverCombo)
        }
        if (deployPathField.text.isBlank()) {
            return ValidationInfo("部署路径不能为空", deployPathField)
        }
        return null
    }

    override fun doOKAction() {
        val moduleName = moduleCombo.selectedItem as? String
        val module = mavenProjects.find { it.name == moduleName }
        val serverName = serverCombo.selectedItem as? String
        val serverId = servers.find { it.name == serverName }?.id ?: ""

        result = if (existingConfig != null) {
            existingConfig.copy(
                name = moduleName ?: "",
                serverId = serverId,
                pomPath = module?.pomPath ?: "pom.xml",
                deployPath = deployPathField.text.trim(),
                startCommand = startCommandField.text.trim(),
                stopScript = stopScriptField.text.trim()
            )
        } else {
            ServiceConfig(
                name = moduleName ?: "",
                serverId = serverId,
                pomPath = module?.pomPath ?: "pom.xml",
                deployPath = deployPathField.text.trim(),
                startCommand = startCommandField.text.trim(),
                stopScript = stopScriptField.text.trim()
            )
        }
        super.doOKAction()
    }

    private fun loadMavenProjects(): List<MavenProjectInfo> {
        val ideaProjects = loadIdeaMavenProjects()
        if (ideaProjects.isNotEmpty()) {
            return ideaProjects
        }
        return scanMavenProjectsFromDisk()
    }

    private fun loadIdeaMavenProjects(): List<MavenProjectInfo> {
        return try {
            val manager = MavenProjectsManager.getInstance(project)
            manager.projects.mapNotNull { mavenProject ->
                try {
                    MavenProjectInfo(mavenProject.displayName, mavenProject.file.path)
                } catch (e: Exception) {
                    null
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun scanMavenProjectsFromDisk(): List<MavenProjectInfo> {
        val basePath = project.basePath ?: return emptyList()
        val baseDir = File(basePath)
        if (!baseDir.isDirectory) return emptyList()

        return findPomFiles(baseDir)
            .sorted()
            .map { pomFile ->
                val moduleDir = pomFile.parentFile ?: baseDir
                MavenProjectInfo(name = moduleDir.name, pomPath = pomFile.absolutePath)
            }
    }

    private fun findPomFiles(dir: File, depth: Int = 0): List<File> {
        if (depth > MAX_SCAN_DEPTH) return emptyList()

        val result = mutableListOf<File>()
        dir.listFiles()?.forEach { file ->
            if (!file.isDirectory) return@forEach
            if (file.name in IGNORED_DIRS) return@forEach

            val pomFile = File(file, "pom.xml")
            if (pomFile.exists()) {
                result.add(pomFile)
            }
            result.addAll(findPomFiles(file, depth + 1))
        }
        return result
    }

    private data class MavenProjectInfo(
        val name: String,
        val pomPath: String
    )

    companion object {
        private const val MAX_SCAN_DEPTH = 4
        private val IGNORED_DIRS = setOf(
            ".git", ".svn", ".hg", ".idea", "target", "build", "out", "node_modules", ".gradle"
        )
    }
}