package com.ecds.deploy.toolwindow

import com.intellij.openapi.project.Project
import com.intellij.ui.dsl.builder.panel
import javax.swing.JPanel

class DeployPanel(private val project: Project) : JPanel() {

    init {
        layout = java.awt.BorderLayout()
        add(createMainPanel(), java.awt.BorderLayout.CENTER)
    }

    private fun createMainPanel(): JPanel {
        return panel {
            row {
                label("ECDS Deploy Helper")
            }
            row {
                label("功能开发中...")
            }
        }
    }
}
