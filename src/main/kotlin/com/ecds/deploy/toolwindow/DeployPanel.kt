package com.ecds.deploy.toolwindow

import com.ecds.deploy.ui.action.AddServerAction
import com.ecds.deploy.ui.action.AddServiceAction
import com.ecds.deploy.ui.action.BuildAction
import com.ecds.deploy.ui.action.DeployAllAction
import com.ecds.deploy.ui.action.StartAction
import com.ecds.deploy.ui.action.StopAction
import com.ecds.deploy.ui.action.UploadAction
import com.ecds.deploy.ui.panel.TabbedConsole
import com.ecds.deploy.ui.tree.ServiceTree
import com.ecds.deploy.ssh.SshManager
import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionToolbar
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.ui.JBSplitter
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout

class DeployPanel(
    private val project: Project,
    parentDisposable: Disposable
) : JBPanel<DeployPanel>(BorderLayout()), Disposable {

    private val serviceTree: ServiceTree
    private val tabbedConsole: TabbedConsole
    private val actionToolbar: ActionToolbar

    init {
        border = JBUI.Borders.empty(4, 4, 4, 4)

        tabbedConsole = TabbedConsole(project, parentDisposable)
        serviceTree = ServiceTree(project)

        val refreshCallback: () -> Unit = { serviceTree.refresh() }

        val addGroup = DefaultActionGroup("添加", true).apply {
            templatePresentation.icon = AllIcons.General.Add
            templatePresentation.description = "添加服务器或服务"
            add(AddServerAction(project, refreshCallback))
            add(AddServiceAction(project, refreshCallback))
        }

        val actionGroup = DefaultActionGroup().apply {
            add(addGroup)
            addSeparator()
            add(BuildAction(project, serviceTree, tabbedConsole))
            add(UploadAction(project, serviceTree, tabbedConsole))
            add(StartAction(project, serviceTree, tabbedConsole))
            add(StopAction(project, serviceTree, tabbedConsole))
            addSeparator()
            add(DeployAllAction(project, serviceTree, tabbedConsole))
        }

        actionToolbar = ActionManager.getInstance().createActionToolbar(
            "ECDS.Deploy.Toolbar",
            actionGroup,
            true
        ).apply {
            setTargetComponent(this@DeployPanel)
        }

        add(actionToolbar.component, BorderLayout.NORTH)

        val treeScrollPane = JBScrollPane(serviceTree).apply {
            border = JBUI.Borders.empty()
            minimumSize = java.awt.Dimension(180, 0)
        }

        val splitter = JBSplitter(false, 0.22f).apply {
            firstComponent = treeScrollPane
            secondComponent = tabbedConsole.component
        }
        add(splitter, BorderLayout.CENTER)

        serviceTree.addTreeSelectionListener {
            val service = serviceTree.getSelectedService()
            if (service != null && !tabbedConsole.hasConsole(service.id)) {
                tabbedConsole.getOrCreateConsole(service.id, service.name)
            }
            if (service != null) {
                tabbedConsole.switchTo(service.id)
            }
            actionToolbar.updateActionsAsync()
        }

        Disposer.register(parentDisposable, this)
    }

    override fun dispose() {
        SshManager.disconnectAll()
    }
}