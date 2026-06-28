package com.ecds.deploy.ui.panel

import com.intellij.icons.AllIcons
import com.intellij.execution.filters.TextConsoleBuilderFactory
import com.intellij.execution.ui.ConsoleView
import com.intellij.execution.ui.ConsoleViewContentType
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.actionSystem.ActionPlaces
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.util.Disposer
import com.intellij.ui.AnActionButton
import com.intellij.ui.tabs.JBTabs
import com.intellij.ui.tabs.JBTabsFactory
import com.intellij.ui.tabs.TabInfo
import javax.swing.JComponent

class TabbedConsole(
    private val project: Project,
    parentDisposable: Disposable
) {

    val tabs: JBTabs = JBTabsFactory.createTabs(project, parentDisposable)
    val component: JComponent get() = tabs.component

    private val consoleMap = LinkedHashMap<String, ConsoleView>()
    private val tabInfoMap = LinkedHashMap<String, TabInfo>()

    init {
        Disposer.register(parentDisposable) {
            consoleMap.values.forEach { Disposer.dispose(it) }
        }
    }

    fun getOrCreateConsole(serviceId: String, serviceName: String): ConsoleView {
        return consoleMap.getOrPut(serviceId) {
            val console = TextConsoleBuilderFactory.getInstance().createBuilder(project).console
            val tabInfo = TabInfo(console.component)
            tabInfo.setText(serviceName)
            tabInfo.setIcon(AllIcons.Nodes.Console)
            tabInfo.setTabLabelActions(
                DefaultActionGroup(
                    object : AnActionButton("关闭此控制台", AllIcons.Actions.Close) {
                        override fun actionPerformed(e: AnActionEvent) {
                            closeTab(serviceId)
                        }
                    }
                ),
                ActionPlaces.UNKNOWN
            )
            tabs.addTab(tabInfo)
            tabInfoMap[serviceId] = tabInfo
            console
        }
    }

    fun switchTo(serviceId: String) {
        val tabInfo = tabInfoMap[serviceId] ?: return
        tabs.select(tabInfo, true)
    }

    fun activeConsole(): ConsoleView? {
        val selectedInfo = tabs.selectedInfo ?: return null
        return tabInfoMap.entries.find { it.value == selectedInfo }?.let {
            consoleMap[it.key]
        }
    }

    fun println(text: String) {
        invokeLater {
            activeConsole()?.print("${stripAnsi(text)}\n", ConsoleViewContentType.NORMAL_OUTPUT)
        }
    }

    fun error(text: String) {
        invokeLater {
            activeConsole()?.print("${stripAnsi(text)}\n", ConsoleViewContentType.ERROR_OUTPUT)
        }
    }

    fun info(text: String) {
        invokeLater {
            activeConsole()?.print("${stripAnsi(text)}\n", ConsoleViewContentType.SYSTEM_OUTPUT)
        }
    }

    fun clear(serviceId: String? = null) {
        invokeLater {
            if (serviceId != null) {
                consoleMap[serviceId]?.clear()
            } else {
                activeConsole()?.clear()
            }
        }
    }

    fun closeTab(serviceId: String) {
        val console = consoleMap.remove(serviceId) ?: return
        val tabInfo = tabInfoMap.remove(serviceId) ?: return
        tabs.removeTab(tabInfo)
        Disposer.dispose(console)
    }

    fun hasConsole(serviceId: String): Boolean {
        return consoleMap.containsKey(serviceId)
    }

    private fun invokeLater(action: () -> Unit) {
        if (ApplicationManager.getApplication().isDispatchThread) {
            action()
        } else {
            ApplicationManager.getApplication().invokeLater(action)
        }
    }

    companion object {
        private val ANSI_PATTERN = Regex("\u001B\\[[;\\d]*m")

        private fun stripAnsi(text: String): String {
            return ANSI_PATTERN.replace(text, "")
        }
    }
}