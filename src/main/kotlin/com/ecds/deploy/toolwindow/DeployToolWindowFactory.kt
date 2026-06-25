package com.ecds.deploy.toolwindow

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.IconLoader
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory

class DeployToolWindowFactory : ToolWindowFactory {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val deployPanel = DeployPanel(project, toolWindow.disposable)
        val content = ContentFactory.getInstance().createContent(deployPanel, "", false)
        toolWindow.contentManager.addContent(content)
        toolWindow.setIcon(IconLoader.getIcon("/icons/rock-plugin.svg", javaClass))
    }
}
