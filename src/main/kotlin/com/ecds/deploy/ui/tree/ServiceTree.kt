package com.ecds.deploy.ui.tree

import com.ecds.deploy.config.DeploySettings
import com.ecds.deploy.config.ServerConfig
import com.ecds.deploy.config.ServiceConfig
import com.ecds.deploy.config.ServiceType
import com.ecds.deploy.ui.dialog.ServerConfigDialog
import com.ecds.deploy.ui.dialog.ServiceConfigDialog
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.ColoredTreeCellRenderer
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.TreeUIHelper
import com.intellij.ui.treeStructure.Tree
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath

class ServiceTree(private val project: Project) : Tree() {

    private val settings = DeploySettings.getInstance(project)

    init {
        model = DefaultTreeModel(DefaultMutableTreeNode("Root"))
        setCellRenderer(ServiceTreeCellRenderer())
        isRootVisible = false
        showsRootHandles = true
        addMouseListener(ContextMenuMouseListener())
        putClientProperty("JTree.lineStyle", "Angled")

        TreeUIHelper.getInstance().installTreeSpeedSearch(this)

        refresh()
    }

    fun refresh() {
        val selectionPath = selectionPath
        val selectedNode = selectionPath?.lastPathComponent as? DefaultMutableTreeNode
        val selectedUserObject = selectedNode?.userObject as? TreeNodeData

        // 记录当前展开的服务器节点
        val expandedServerIds = collectExpandedServerIds()

        val root = DefaultMutableTreeNode("Root")
        val servers = settings.getServers()
        val services = settings.getServices()

        servers.forEach { server ->
            val serverNode = DefaultMutableTreeNode(TreeNodeData.ServerNode(server))
            val serverServices = services.filter { it.serverId == server.id }

            serverServices.forEach { service ->
                serverNode.add(DefaultMutableTreeNode(TreeNodeData.ServiceNode(service)))
            }

            root.add(serverNode)
        }

        if (servers.isEmpty()) {
            root.add(DefaultMutableTreeNode("暂无服务器"))
        }

        (model as DefaultTreeModel).setRoot(root)

        // 恢复展开状态
        restoreExpandedState(root, expandedServerIds)

        // 恢复选择
        if (selectedUserObject != null) {
            restoreSelection(root, selectedUserObject)
        }
    }

    /**
     * 收集当前所有展开的服务器节点 ID
     */
    private fun collectExpandedServerIds(): Set<String> {
        val expandedIds = mutableSetOf<String>()
        val root = model.root as? DefaultMutableTreeNode ?: return expandedIds
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i) as? DefaultMutableTreeNode ?: continue
            val userObject = child.userObject
            if (userObject is TreeNodeData.ServerNode) {
                val path = TreePath(child.path)
                if (isExpanded(path)) {
                    expandedIds.add(userObject.config.id)
                }
            }
        }
        return expandedIds
    }

    /**
     * 根据服务器 ID 恢复展开状态
     */
    private fun restoreExpandedState(root: DefaultMutableTreeNode, expandedServerIds: Set<String>) {
        if (expandedServerIds.isEmpty()) return
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i) as? DefaultMutableTreeNode ?: continue
            val userObject = child.userObject
            if (userObject is TreeNodeData.ServerNode && userObject.config.id in expandedServerIds) {
                expandPath(TreePath(child.path))
            }
        }
    }

    private fun restoreSelection(root: DefaultMutableTreeNode, target: TreeNodeData) {
        val path = findNode(root, target)
        if (path != null) {
            selectionPath = path
        }
    }

    private fun findNode(node: DefaultMutableTreeNode, target: TreeNodeData): TreePath? {
        val userObject = node.userObject
        if (userObject is TreeNodeData && matches(userObject, target)) {
            return TreePath(node.path)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChildAt(i) as? DefaultMutableTreeNode ?: continue
            val result = findNode(child, target)
            if (result != null) return result
        }
        return null
    }

    private fun matches(a: TreeNodeData, b: TreeNodeData): Boolean {
        return when {
            a is TreeNodeData.ServerNode && b is TreeNodeData.ServerNode ->
                a.config.id == b.config.id
            a is TreeNodeData.ServiceNode && b is TreeNodeData.ServiceNode ->
                a.config.id == b.config.id
            else -> false
        }
    }

    fun getSelectedService(): ServiceConfig? {
        val path = selectionPath ?: return null
        val node = path.lastPathComponent as? DefaultMutableTreeNode ?: return null
        return (node.userObject as? TreeNodeData.ServiceNode)?.config
    }

    private inner class ContextMenuMouseListener : MouseAdapter() {
        override fun mousePressed(e: MouseEvent) {
            if (e.isPopupTrigger) {
                showContextMenu(e)
            }
        }

        override fun mouseReleased(e: MouseEvent) {
            if (e.isPopupTrigger) {
                showContextMenu(e)
            }
        }

        private fun showContextMenu(e: MouseEvent) {
            val path = getPathForLocation(e.x, e.y) ?: return
            selectionPath = path
            val node = path.lastPathComponent as? DefaultMutableTreeNode ?: return
            val userObject = node.userObject

            val actionGroup = DefaultActionGroup()

            when (userObject) {
                is TreeNodeData.ServerNode -> {
                    actionGroup.add(AddServiceToServerAction(userObject.config))
                    actionGroup.addSeparator()
                    actionGroup.add(EditServerAction(userObject.config))
                    actionGroup.addSeparator()
                    actionGroup.add(DeleteServerAction(userObject.config))
                }
                is TreeNodeData.ServiceNode -> {
                    actionGroup.add(EditServiceAction(userObject.config))
                    actionGroup.addSeparator()
                    actionGroup.add(DeleteServiceAction(userObject.config))
                }
            }

            if (actionGroup.childrenCount > 0) {
                val popup = ActionManager.getInstance()
                    .createActionPopupMenu("ECDS.Tree.ContextMenu", actionGroup)
                popup.component.show(e.component, e.x, e.y)
            }
        }
    }

    private inner class EditServerAction(private val config: ServerConfig) :
        AnAction("编辑服务器", "编辑服务器配置", AllIcons.Actions.Edit), DumbAware {

        override fun actionPerformed(e: AnActionEvent) {
            val dialog = ServerConfigDialog(project, config)
            if (dialog.showAndGet()) {
                dialog.result?.let {
                    settings.updateServer(it, dialog.password)
                    refresh()
                }
            }
        }
    }

    private inner class DeleteServerAction(private val config: ServerConfig) :
        AnAction("删除服务器", "删除服务器及其关联服务", AllIcons.General.Remove), DumbAware {

        override fun actionPerformed(e: AnActionEvent) {
            val result = Messages.showYesNoDialog(
                project,
                "确定要删除服务器 \"${config.name}\" 吗？\n关联的服务也会被删除。",
                "确认删除",
                Messages.getQuestionIcon()
            )
            if (result == Messages.YES) {
                settings.getServicesByServer(config.id).forEach {
                    settings.removeService(it.id)
                }
                settings.removeServer(config.id)
                refresh()
            }
        }
    }

    private inner class AddServiceToServerAction(private val serverConfig: ServerConfig) :
        AnAction("添加服务", "为此服务器添加服务", AllIcons.Nodes.Artifact), DumbAware {

        override fun actionPerformed(e: AnActionEvent) {
            val dialog = ServiceConfigDialog(project, preselectedServerId = serverConfig.id)
            if (dialog.showAndGet()) {
                dialog.result?.let {
                    settings.addService(it)
                    refresh()
                }
            }
        }
    }

    private inner class EditServiceAction(private val config: ServiceConfig) :
        AnAction("编辑服务", "编辑服务配置", AllIcons.Actions.Edit), DumbAware {

        override fun actionPerformed(e: AnActionEvent) {
            val dialog = ServiceConfigDialog(project, config)
            if (dialog.showAndGet()) {
                dialog.result?.let {
                    settings.updateService(it)
                    refresh()
                }
            }
        }
    }

    private inner class DeleteServiceAction(private val config: ServiceConfig) :
        AnAction("删除服务", "删除服务配置", AllIcons.General.Remove), DumbAware {

        override fun actionPerformed(e: AnActionEvent) {
            val result = Messages.showYesNoDialog(
                project,
                "确定要删除服务 \"${config.name}\" 吗？",
                "确认删除",
                Messages.getQuestionIcon()
            )
            if (result == Messages.YES) {
                settings.removeService(config.id)
                refresh()
            }
        }
    }

    private class ServiceTreeCellRenderer : ColoredTreeCellRenderer() {
        override fun customizeCellRenderer(
            tree: javax.swing.JTree,
            value: Any,
            selected: Boolean,
            expanded: Boolean,
            leaf: Boolean,
            row: Int,
            hasFocus: Boolean
        ) {
            val node = value as? DefaultMutableTreeNode
            val userObject = node?.userObject

            when (userObject) {
                is TreeNodeData.ServerNode -> {
                    icon = AllIcons.Nodes.Folder
                    append(userObject.config.name)
                    val env = userObject.config.environment
                    if (env.isNotBlank()) {
                        append("  $env", SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)
                    }
                }
                is TreeNodeData.ServiceNode -> {
                    icon = when (userObject.config.type) {
                        ServiceType.FRONTEND -> AllIcons.Nodes.WebFolder
                        ServiceType.BACKEND -> AllIcons.Nodes.Artifact
                    }
                    append(userObject.config.name)
                }
                is String -> {
                    icon = AllIcons.Nodes.EmptyNode
                    append(userObject, SimpleTextAttributes.GRAYED_ATTRIBUTES)
                }
            }
        }
    }
}
