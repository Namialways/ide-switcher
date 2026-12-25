package com.ideswitcher.actions

import com.ideswitcher.core.JumpHandoff
import com.ideswitcher.core.JumpHandoffPayload
import com.ideswitcher.settings.SwitcherSettingsState
import com.intellij.openapi.application.ApplicationActivationListener
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.LogicalPosition
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.wm.IdeFrame
import com.intellij.util.Alarm

object HandoffApplier {

    private val settleAlarm: Alarm by lazy {
        Alarm(Alarm.ThreadToUse.SWING_THREAD, SwitcherSettingsState.getInstance())
    }

    /**
     * 尝试针对当前激活编辑器消费通用跳转握手文件并精准定位行列（支持普通文本与 PyCharm Notebook 编辑器）。
     * 为避免 PyCharm 自身异步 CommandLineProcessor 在窗口激活后 200~300ms 覆盖光标，
     * 消费后立即定位一次，并在 350ms 后用同一份握手载荷再稳妥落位一次。
     */
    fun tryApply(project: Project?, explicitFile: VirtualFile? = null, explicitEditor: FileEditor? = null): Boolean {
        if (project == null || project.isDisposed) return false
        if (!JumpHandoff.getHandoffFile().isFile) return false

        val fem = FileEditorManager.getInstance(project)
        val file = explicitFile ?: fem.selectedFiles.firstOrNull() ?: return false
        if (!file.isInLocalFileSystem) return false

        val editor = resolveEditor(fem, explicitEditor) ?: return false
        if (editor.isDisposed || editor.document.lineCount <= 0) return false
        val handoff = JumpHandoff.consumeMatching(file.path) ?: return false

        applyToEditor(editor, handoff)

        // 冷启动时 IDE 自身异步 CLI 处理或上次光标恢复可能晚于首次定位，在 350ms 与 1000ms 各复核落位一次
        settleAlarm.cancelAllRequests()
        for (delay in listOf(350, 1000)) {
            settleAlarm.addRequest({
                if (project.isDisposed) return@addRequest
                val currentFem = FileEditorManager.getInstance(project)
                val currentFile = currentFem.selectedFiles.firstOrNull() ?: return@addRequest
                if (JumpHandoff.normalizePathForCompare(currentFile.path) !=
                    JumpHandoff.normalizePathForCompare(handoff.filePath)
                ) {
                    return@addRequest
                }
                val currentEditor = resolveEditor(currentFem, null) ?: return@addRequest
                applyToEditor(currentEditor, handoff)
            }, delay)
        }

        return true
    }

    private fun applyToEditor(editor: Editor, handoff: JumpHandoffPayload) {
        if (editor.isDisposed) return
        val doc = editor.document
        if (doc.lineCount <= 0) return

        val lines = List(doc.lineCount) { i ->
            val start = doc.getLineStartOffset(i)
            val end = doc.getLineEndOffset(i)
            doc.charsSequence.subSequence(start, end).toString()
        }

        val match = JumpHandoff.matchDocumentLine(lines, handoff) ?: return
        val safeLine = match.line.coerceIn(0, doc.lineCount - 1)
        val lineLen = doc.getLineEndOffset(safeLine) - doc.getLineStartOffset(safeLine)
        val safeCol = match.column.coerceIn(0, lineLen.coerceAtLeast(0))

        editor.caretModel.moveToLogicalPosition(LogicalPosition(safeLine, safeCol))
        editor.scrollingModel.scrollToCaret(ScrollType.CENTER)
    }

    private fun resolveEditor(fem: FileEditorManager, explicitEditor: FileEditor?): Editor? {
        if (explicitEditor is TextEditor) {
            return explicitEditor.editor
        }
        val selected = fem.selectedEditor
        if (selected is TextEditor) {
            return selected.editor
        }
        return fem.selectedTextEditor
    }
}

class HandoffFileEditorListener : FileEditorManagerListener {
    private val openRetryAlarm: Alarm by lazy {
        Alarm(Alarm.ThreadToUse.SWING_THREAD, SwitcherSettingsState.getInstance())
    }

    override fun fileOpened(source: FileEditorManager, file: VirtualFile) {
        if (!JumpHandoff.getHandoffFile().isFile) return
        val project = source.project
        ApplicationManager.getApplication().invokeLater {
            if (HandoffApplier.tryApply(project, file, source.getSelectedEditor(file))) return@invokeLater
            // 冷启动打开 .ipynb 时，Notebook 编辑器内容可能稍后才填充完成，延迟复检
            openRetryAlarm.cancelAllRequests()
            openRetryAlarm.addRequest({
                if (!project.isDisposed && !HandoffApplier.tryApply(project, file, source.getSelectedEditor(file)) &&
                    JumpHandoff.getHandoffFile().isFile
                ) {
                    openRetryAlarm.addRequest({
                        if (!project.isDisposed) {
                            HandoffApplier.tryApply(project, file, source.getSelectedEditor(file))
                        }
                    }, 700)
                }
            }, 350)
        }
    }

    override fun selectionChanged(event: FileEditorManagerEvent) {
        val project = event.manager.project
        ApplicationManager.getApplication().invokeLater {
            HandoffApplier.tryApply(project, event.newFile, event.newEditor)
        }
    }
}

class HandoffActivationListener : ApplicationActivationListener {
    private val alarm: Alarm by lazy {
        Alarm(Alarm.ThreadToUse.SWING_THREAD, SwitcherSettingsState.getInstance())
    }

    override fun applicationActivated(ideFrame: IdeFrame) {
        if (!JumpHandoff.getHandoffFile().isFile) return
        val project = ideFrame.project ?: ProjectManager.getInstance().openProjects.firstOrNull() ?: return

        ApplicationManager.getApplication().invokeLater {
            if (!HandoffApplier.tryApply(project)) {
                // CLI 切换目标标签页有时略晚于窗口置顶，在 200ms / 500ms 复检（零轮询，命中即停）
                alarm.cancelAllRequests()
                alarm.addRequest({
                    if (!project.isDisposed && !HandoffApplier.tryApply(project) && JumpHandoff.getHandoffFile().isFile) {
                        alarm.addRequest({
                            if (!project.isDisposed) {
                                HandoffApplier.tryApply(project)
                            }
                        }, 300)
                    }
                }, 200)
            }
        }
    }
}
