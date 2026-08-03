package com.ecds.deploy.ui.dialog

import com.ecds.deploy.config.DeploySettings
import com.ecds.deploy.config.PackageManager
import com.ecds.deploy.config.ServiceConfig
import com.ecds.deploy.config.ServiceType
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.ui.ValidationInfo
import org.jetbrains.idea.maven.project.MavenProjectsManager
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import java.io.File
import javax.swing.JComponent
import javax.swing.JPanel

class ServiceConfigDialog(
    private val project: Project,
    private val existingConfig: ServiceConfig? = null,
    private val preselectedServerId: String? = null
) : DialogWrapper(true) {

    private val settings = DeploySettings.getInstance(project)
    private val servers = settings.getServers()
    private val serverNames = servers.map { it.name }

    // ---- 类型选择（ComboBox） ----
    private val typeCombo = ComboBox(arrayOf("后端服务", "前端服务")).apply {
        selectedIndex = if (existingConfig?.isFrontend == true) 1 else 0
    }
    private val selectedType: ServiceType
        get() = if (typeCombo.selectedIndex == 1) ServiceType.FRONTEND else ServiceType.BACKEND

    // ---- 后端字段 ----
    private val mavenProjects = loadMavenProjects()
    private val moduleNames = mavenProjects.map { it.name }
    private val moduleCombo = ComboBox(moduleNames.toTypedArray()).apply {
        if (existingConfig != null) {
            selectedItem = existingConfig.name
        } else if (moduleNames.isNotEmpty()) {
            selectedIndex = 0
        }
    }
    private val backendDeployPathField = JBTextField(existingConfig?.deployPath ?: "").apply {
        emptyText.setText("/app/services/ecds-bop")
    }
    private val startCommandField = JBTextField(existingConfig?.startCommand ?: "").apply {
        emptyText.setText("startbop.sh")
    }
    private val stopScriptField = JBTextField(existingConfig?.stopScript ?: "").apply {
        emptyText.setText("stopbop.sh")
    }

    // ---- 公共字段 ----
    private val serverCombo = ComboBox(serverNames.toTypedArray()).apply {
        if (existingConfig != null) {
            selectedItem = servers.find { it.id == existingConfig.serverId }?.name
        } else if (preselectedServerId != null) {
            selectedItem = servers.find { it.id == preselectedServerId }?.name
                ?: serverNames.firstOrNull()
        } else {
            selectedIndex = if (serverNames.isNotEmpty()) 0 else -1
        }
    }

    // ---- 前端字段 ----
    private val projectPathField = TextFieldWithBrowseButton().apply {
        text = existingConfig?.projectPath ?: ""
        addBrowseFolderListener(
            "选择前端项目目录", "选择前端项目根目录",
            project,
            FileChooserDescriptorFactory.createSingleFolderDescriptor()
        )
    }
    private val packageManagerCombo = ComboBox(
        PackageManager.values().map { it.displayName() }.toTypedArray()
    ).apply {
        selectedItem = (existingConfig?.packageManager ?: PackageManager.AUTO).displayName()
    }
    private val buildCommandField = JBTextField(existingConfig?.buildCommand ?: "npm run build").apply {
        emptyText.setText("npm run build")
    }
    private val outputDirField = JBTextField(existingConfig?.outputDir ?: "dist").apply {
        emptyText.setText("dist")
    }
    private val nodePathField = TextFieldWithBrowseButton().apply {
        text = existingConfig?.nodePath ?: ""
        addBrowseFolderListener(
            "选择 Node.js 目录", "选择 Node 可执行文件所在目录",
            project,
            FileChooserDescriptorFactory.createSingleFolderDescriptor()
        )
    }
    private val frontendDeployPathField = JBTextField(existingConfig?.deployPath ?: "").apply {
        emptyText.setText("/usr/share/nginx/html/xxx")
    }
    private val remoteBackupPathField = JBTextField(existingConfig?.remoteBackupPath ?: "").apply {
        emptyText.setText("留空则自动计算")
    }
    private val backupCountField = JBTextField((existingConfig?.backupCount ?: 5).toString()).apply {
        emptyText.setText("5")
    }
    private val preUploadCommandField = JBTextField(existingConfig?.preUploadCommand ?: "").apply {
        emptyText.setText("如 nginx -s stop（可选）")
    }
    private val postUploadCommandField = JBTextField(existingConfig?.postUploadCommand ?: "").apply {
        emptyText.setText("如 nginx -s reload（可选）")
    }

    // ---- 内容面板引用（用于显隐切换） ----
    private lateinit var backendPanel: JPanel
    private lateinit var frontendPanel: JPanel

    var result: ServiceConfig? = null
        private set

    init {
        title = if (existingConfig == null) "新建服务" else "编辑服务"
        init()
        setSize(520, preferredSize.height)
    }

    override fun createCenterPanel(): JComponent {
        // 后端面板
        backendPanel = panel {
            group("基本信息") {
                row("应用服务") {
                    cell(moduleCombo).resizableColumn().align(AlignX.FILL)
                }
            }
            group("部署配置") {
                row("部署路径") {
                    cell(backendDeployPathField).resizableColumn().align(AlignX.FILL)
                }
            }
            group("运行命令") {
                row("启动命令") {
                    cell(startCommandField).resizableColumn().align(AlignX.FILL)
                }
                row("停止脚本") {
                    cell(stopScriptField).resizableColumn().align(AlignX.FILL)
                }
            }
        }

        // 前端面板
        frontendPanel = panel {
            group("项目配置") {
                row("项目路径") {
                    cell(projectPathField).resizableColumn().align(AlignX.FILL)
                }
                row("包管理器") {
                    cell(packageManagerCombo).resizableColumn().align(AlignX.FILL)
                }
                row("构建命令") {
                    cell(buildCommandField).resizableColumn().align(AlignX.FILL)
                }
                row("产物目录") {
                    cell(outputDirField).resizableColumn().align(AlignX.FILL)
                }
                row("Node 路径") {
                    cell(nodePathField).resizableColumn().align(AlignX.FILL)
                }
            }
            group("部署配置 ") {
                row("部署路径") {
                    cell(frontendDeployPathField).resizableColumn().align(AlignX.FILL)
                }
                row("远程备份路径") {
                    cell(remoteBackupPathField).resizableColumn().align(AlignX.FILL)
                }
                row("保留备份数") {
                    cell(backupCountField).resizableColumn().align(AlignX.FILL)
                }
            }
            group("可选命令") {
                row("上传前命令") {
                    cell(preUploadCommandField).resizableColumn().align(AlignX.FILL)
                }
                row("上传后命令") {
                    cell(postUploadCommandField).resizableColumn().align(AlignX.FILL)
                }
            }
        }

        // 类型切换：直接操作 JPanel 的 isVisible
        typeCombo.addActionListener {
            backendPanel.isVisible = selectedType == ServiceType.BACKEND
            frontendPanel.isVisible = selectedType == ServiceType.FRONTEND
        }
        backendPanel.isVisible = selectedType == ServiceType.BACKEND
        frontendPanel.isVisible = selectedType == ServiceType.FRONTEND

        // 主面板
        return panel {
            row("服务器") {
                cell(serverCombo).resizableColumn().align(AlignX.FILL)
            }
            row("服务类型") {
                cell(typeCombo).resizableColumn().align(AlignX.FILL)
            }
            row {
                cell(backendPanel).align(AlignX.FILL).resizableColumn()
            }
            row {
                cell(frontendPanel).align(AlignX.FILL).resizableColumn()
            }
        }
    }

    private fun activeDeployPath(): String {
        return if (selectedType == ServiceType.FRONTEND) {
            frontendDeployPathField.text
        } else {
            backendDeployPathField.text
        }
    }

    override fun doValidate(): ValidationInfo? {
        if (serverCombo.selectedItem == null) {
            return ValidationInfo("请选择服务器", serverCombo)
        }
        val deployPath = activeDeployPath()
        if (deployPath.isBlank()) {
            val field = if (selectedType == ServiceType.FRONTEND) frontendDeployPathField else backendDeployPathField
            return ValidationInfo("部署路径不能为空", field)
        }
        if (selectedType == ServiceType.BACKEND) {
            if (mavenProjects.isEmpty()) return ValidationInfo("未识别到 Maven 模块")
            if (moduleCombo.selectedItem == null) return ValidationInfo("请选择 Maven 模块", moduleCombo)
        } else {
            if (projectPathField.text.isBlank()) return ValidationInfo("前端项目路径不能为空", projectPathField)
            val resolvedProjectDir = resolveFrontendProjectDir()
            if (resolvedProjectDir != null && !resolvedProjectDir.exists()) {
                return ValidationInfo("前端项目目录不存在: ${resolvedProjectDir.absolutePath}", projectPathField)
            }
            val countText = backupCountField.text.trim()
            if (countText.isNotBlank() && countText.toIntOrNull() == null) {
                return ValidationInfo("保留备份数必须为数字", backupCountField)
            }
        }
        return null
    }

    override fun doOKAction() {
        val serverName = serverCombo.selectedItem as? String
        val serverId = servers.find { it.name == serverName }?.id ?: ""
        val deployPath = activeDeployPath().trim()

        result = if (selectedType == ServiceType.FRONTEND) {
            val base = existingConfig ?: ServiceConfig()
            base.copy(
                type = ServiceType.FRONTEND,
                name = resolveFrontendServiceName(),
                serverId = serverId,
                deployPath = deployPath,
                projectPath = projectPathField.text.trim(),
                buildCommand = buildCommandField.text.trim().ifBlank { "npm run build" },
                outputDir = outputDirField.text.trim().ifBlank { "dist" },
                packageManager = resolvePackageManager(),
                nodePath = nodePathField.text.trim().ifBlank { null },
                backupCount = backupCountField.text.trim().toIntOrNull() ?: 5,
                remoteBackupPath = remoteBackupPathField.text.trim(),
                preUploadCommand = preUploadCommandField.text.trim(),
                postUploadCommand = postUploadCommandField.text.trim()
            )
        } else {
            val base = existingConfig ?: ServiceConfig()
            base.copy(
                type = ServiceType.BACKEND,
                name = moduleCombo.selectedItem as? String ?: "",
                serverId = serverId,
                pomPath = mavenProjects.find { it.name == moduleCombo.selectedItem }?.pomPath ?: "pom.xml",
                deployPath = deployPath,
                startCommand = startCommandField.text.trim(),
                stopScript = stopScriptField.text.trim()
            )
        }
        super.doOKAction()
    }

    private fun resolveFrontendServiceName(): String {
        val path = projectPathField.text.trim()
        if (path.isBlank()) return "前端服务"
        return File(path).name.ifBlank { "前端服务" }
    }

    private fun resolveFrontendProjectDir(): File? {
        val path = projectPathField.text.trim()
        if (path.isBlank()) return null
        val file = File(path)
        return if (file.isAbsolute) file else project.basePath?.let { File(it, path) }
    }

    private fun resolvePackageManager(): PackageManager {
        val selected = packageManagerCombo.selectedItem as? String ?: return PackageManager.AUTO
        return PackageManager.values().find { it.displayName() == selected } ?: PackageManager.AUTO
    }

    private fun loadMavenProjects(): List<MavenProjectInfo> {
        return loadIdeaMavenProjects().ifEmpty { scanMavenProjectsFromDisk() }
    }

    private fun loadIdeaMavenProjects(): List<MavenProjectInfo> {
        return try {
            MavenProjectsManager.getInstance(project).projects.mapNotNull { mavenProject ->
                try {
                    MavenProjectInfo(mavenProject.displayName, mavenProject.file.path)
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun scanMavenProjectsFromDisk(): List<MavenProjectInfo> {
        val basePath = project.basePath ?: return emptyList()
        val baseDir = File(basePath)
        if (!baseDir.isDirectory) return emptyList()
        return findPomFiles(baseDir).sorted().map { pomFile ->
            MavenProjectInfo(name = pomFile.parentFile?.name ?: "", pomPath = pomFile.absolutePath)
        }
    }

    private fun findPomFiles(dir: File, depth: Int = 0): List<File> {
        if (depth > MAX_SCAN_DEPTH) return emptyList()
        val result = mutableListOf<File>()
        dir.listFiles()?.forEach { file ->
            if (!file.isDirectory) return@forEach
            if (file.name in IGNORED_DIRS) return@forEach
            val pomFile = File(file, "pom.xml")
            if (pomFile.exists()) result.add(pomFile)
            result.addAll(findPomFiles(file, depth + 1))
        }
        return result
    }

    private fun PackageManager.displayName(): String = when (this) {
        PackageManager.AUTO -> "自动检测"
        PackageManager.NPM -> "npm"
        PackageManager.YARN -> "yarn"
        PackageManager.PNPM -> "pnpm"
    }

    private data class MavenProjectInfo(val name: String, val pomPath: String)

    companion object {
        private const val MAX_SCAN_DEPTH = 4
        private val IGNORED_DIRS = setOf(
            ".git", ".svn", ".hg", ".idea", "target", "build", "out", "node_modules", ".gradle"
        )
    }
}
