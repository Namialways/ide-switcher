package com.ideswitcher.actions

import com.ideswitcher.core.ResolvedIdeTarget
import com.ideswitcher.settings.SwitcherSettingsState
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.PopupStep
import com.intellij.openapi.ui.popup.util.BaseListPopupStep

class ChooseIdeAction : AnAction() {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun actionPerformed(e: AnActionEvent) {
        val settings = SwitcherSettingsState.getInstance()
        val context = SwitchSupport.collectJumpContext(e, settings) ?: return
        val project = e.project

        ProgressManager.getInstance().run(object : Task.Backgroundable(
            project,
            "IDE Switcher: 正在探测已安装的 IDE...",
            false
        ) {
            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                val targets = SwitchSupport.resolveAllTargets(settings)
                    .sortedByDescending { it.detected }

                ApplicationManager.getApplication().invokeLater {
                    val step = object : BaseListPopupStep<ResolvedIdeTarget>("选择目标 IDE 打开当前文件", targets) {
                        override fun getTextFor(value: ResolvedIdeTarget): String {
                            return if (value.detected) {
                                "${value.name}  (${value.executable})"
                            } else {
                                "${value.name}  [未探测到，点击手动指定]"
                            }
                        }

                        override fun onChosen(selectedValue: ResolvedIdeTarget, finalChoice: Boolean): PopupStep<*>? {
                            return doFinalStep {
                                SwitchSupport.executeJump(project, selectedValue, context)
                            }
                        }
                    }

                    val popup = JBPopupFactory.getInstance().createListPopup(step)
                    if (project != null) {
                        popup.showCenteredInCurrentWindow(project)
                    } else {
                        popup.showInFocusCenter()
                    }
                }
            }
        })
    }
}
