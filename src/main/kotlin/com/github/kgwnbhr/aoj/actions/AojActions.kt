package com.github.kgwnbhr.aoj.actions

import com.github.kgwnbhr.aoj.ui.AojMainPanel
import com.github.kgwnbhr.aoj.ui.AojToolWindowFactory
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager

private fun withAojMainPanel(project: Project, block: (AojMainPanel) -> Unit) {
    val tw = ToolWindowManager.getInstance(project).getToolWindow(AojToolWindowFactory.TOOL_WINDOW_ID) ?: return
    tw.activate {
        val component = tw.contentManager.contents.firstOrNull()?.component as? AojMainPanel
        if (component != null) {
            block(component)
        }
    }
}

class RunAojSamplesAction : DumbAwareAction() {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        withAojMainPanel(project) { it.triggerRunSamplesFromAction() }
    }
}

class SubmitToAojAction : DumbAwareAction() {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        withAojMainPanel(project) { it.triggerSubmitFromAction() }
    }
}
