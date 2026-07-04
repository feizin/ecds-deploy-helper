package com.ecds.deploy.ui.dialog

import com.ecds.deploy.config.DeploySettings
import com.ecds.deploy.config.ServerConfig
import com.ecds.deploy.ssh.SshClient
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JRadioButton
import kotlin.concurrent.thread

class ServerConfigDialog(
    private val project: Project,
    private val existingConfig: ServerConfig? = null
) : DialogWrapper(true) {

    private val nameField = JBTextField(existingConfig?.name ?: "").apply {
        emptyText.setText("应用服务器")
    }
    private val hostField = JBTextField(existingConfig?.host ?: "").apply {
        emptyText.setText("192.168.1.100")
    }
    private val portField = JBTextField(existingConfig?.port?.toString() ?: "22").apply {
        emptyText.setText("22")
    }
    private val usernameField = JBTextField(existingConfig?.username ?: "").apply {
        emptyText.setText("root")
    }
    private val passwordField = JBPasswordField().apply {
        if (existingConfig != null) {
            val savedPassword = DeploySettings.getInstance(project).getPassword(existingConfig.id)
            if (savedPassword.isNotEmpty()) {
                text = savedPassword
            }
        }
        emptyText.setText("请输入密码")
    }

    private val existingEnvironment = existingConfig?.environment?.trim() ?: ""
    private val environmentRadios = mutableMapOf<String, JRadioButton>()

    var result: ServerConfig? = null
        private set

    var password: String = ""
        private set

    private val testButton = JButton("测试连接", AllIcons.General.Web).apply {
        isContentAreaFilled = false
        border = null
        margin = JBUI.emptyInsets()
        foreground = JBUI.CurrentTheme.Link.Foreground.ENABLED
        cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
    }

    init {
        title = if (existingConfig == null) "新建服务器" else "编辑服务器"
        testButton.addActionListener { doTestConnection() }
        init()
        setSize(400, preferredSize.height)
    }

    override fun createCenterPanel(): JComponent {
        return panel {
            group("基本信息") {
                row("名称") {
                    cell(nameField)
                        .resizableColumn()
                        .align(AlignX.FILL)
                    comment("服务器显示名称")
                }
                buttonsGroup {
                    row("环境") {
                        listOf("DEV", "SIT", "UAT").forEach { env ->
                            radioButton(env).also { cell ->
                                if (env == existingEnvironment) cell.component.isSelected = true
                                environmentRadios[env] = cell.component
                            }
                        }
                    }
                }
            }
            group("连接信息") {
                row("主机") {
                    cell(hostField)
                        .resizableColumn()
                        .align(AlignX.FILL)
                    comment("服务器 IP 地址")
                }
                row("端口") {
                    cell(portField)
                    comment("SSH 端口，默认 22")
                }
                row("用户") {
                    cell(usernameField)
                        .resizableColumn()
                        .align(AlignX.FILL)
                    comment("SSH 登录用户")
                }
                row("密码") {
                    cell(passwordField)
                        .resizableColumn()
                        .align(AlignX.FILL)
                    comment("SSH 登录密码")
                }
            }
        }.apply {
            border = JBUI.Borders.empty(8)
        }
    }

    override fun createSouthPanel(): JComponent {
        val south = super.createSouthPanel()
        return JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(4, 8, 8, 0)
            add(testButton, BorderLayout.WEST)
            add(south, BorderLayout.EAST)
        }
    }

    private fun doTestConnection() {
        val validation = doValidate()
        if (validation != null) {
            testButton.text = validation.message
            return
        }

        val config = collectConfig() ?: return
        val pwd = String(passwordField.password)

        testButton.text = "测试中..."
        testButton.isEnabled = false

        thread(name = "ssh-test-connection") {
            val client = SshClient(config, pwd)
            val success = client.connect()
            val errorMsg = client.lastError

            ApplicationManager.getApplication().invokeLater({
                client.disconnect()
                testButton.isEnabled = true
                if (success) {
                    testButton.text = "连接成功"
                    testButton.icon = AllIcons.General.GreenCheckmark
                } else {
                    testButton.text = "连接失败"
                    testButton.icon = AllIcons.General.Error
                }
            }, ModalityState.any())
        }
    }

    private fun collectConfig(): ServerConfig? {
        val selectedEnvironment = getSelectedEnvironment()
        return if (existingConfig != null) {
            existingConfig.copy(
                name = nameField.text.trim(),
                host = hostField.text.trim(),
                port = portField.text.toIntOrNull() ?: 22,
                username = usernameField.text.trim(),
                environment = selectedEnvironment
            )
        } else {
            ServerConfig(
                name = nameField.text.trim(),
                host = hostField.text.trim(),
                port = portField.text.toIntOrNull() ?: 22,
                username = usernameField.text.trim(),
                environment = selectedEnvironment
            )
        }
    }

    private fun getSelectedEnvironment(): String {
        return environmentRadios.entries.find { it.value.isSelected }?.key ?: ""
    }

    override fun doValidate(): ValidationInfo? {
        if (nameField.text.isBlank()) {
            return ValidationInfo("服务器名称不能为空", nameField)
        }
        if (hostField.text.isBlank()) {
            return ValidationInfo("主机地址不能为空", hostField)
        }
        val port = portField.text.toIntOrNull()
        if (port == null || port <= 0 || port > 65535) {
            return ValidationInfo("端口必须是1-65535之间的数字", portField)
        }
        if (usernameField.text.isBlank()) {
            return ValidationInfo("用户不能为空", usernameField)
        }
        return null
    }

    override fun doOKAction() {
        result = collectConfig()
        password = String(passwordField.password)
        super.doOKAction()
    }
}
