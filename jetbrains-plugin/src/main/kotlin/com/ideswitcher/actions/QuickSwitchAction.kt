package com.ideswitcher.actions

import com.ideswitcher.settings.SwitcherSettingsState
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.ui.Messages

class QuickSwitchAction : AnAction() {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        if (e.place.contains("Toolbar", ignoreCase = true)) {
            e.presentation.isVisible = SwitcherSettingsState.getInstance().showToolbarButton
        } else {
            e.presentation.isVisible = true
        }
    }

    override fun actionPerformed(e: AnActionEvent) {
        val settings = SwitcherSettingsState.getInstance()
        val context = SwitchSupport.collectJumpContext(e, settings) ?: return
        val project = e.project

        ProgressManager.getInstance().run(object : Task.Backgroundable(
            project,
            "IDE Switcher: 正在准备跳转...",
            false
        ) {
            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                val desiredId = when (settings.defaultTarget) {
                    "lastUsed" -> settings.getLastUsedTargetForProject(context.projectRoot).ifBlank { "antigravity" }
                    else -> settings.defaultTarget
                }

                // 优先按需解析单个目标 IDE，避免扫描其他无关 IDE
                var target = SwitchSupport.resolveSingleTarget(settings, desiredId)
                if (target == null || !target.detected) {
                    val allTargets = SwitchSupport.resolveAllTargets(settings)
                    target = allTargets.find { it.id == desiredId && it.detected }
                        ?: allTargets.find { it.detected }
                        ?: target
                        ?: allTargets.firstOrNull()
                }

                if (target == null) {
                    ApplicationManager.getApplication().invokeLater {
                        Messages.showWarningDialog(project, "未找到任何可用的目标 IDE。", "IDE Switcher")
                    }
                    return
                }

                SwitchSupport.executeJumpInBackground(project, target, context, indicator)
            }
        })
    }
}
