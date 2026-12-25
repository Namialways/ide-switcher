package com.ideswitcher.actions

import com.ideswitcher.core.*
import com.ideswitcher.settings.SwitcherSettingsState
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.wm.WindowManager

object SwitchSupport {

    private val cooldown = LaunchCooldown(1500L)

    /**
     * 按需解析单个目标 IDE（用于一键跳转，避免扫描其他无关 IDE）。
     */
    fun resolveSingleTarget(settings: SwitcherSettingsState, targetId: String): ResolvedIdeTarget? {
        val meta = BuiltinIdeRegistry.targets.find { it.id == targetId }
        if (meta != null) {
            val exe = IdeDetector.resolveExecutable(
                meta = meta,
                configuredPath = settings.getPathFor(meta.id),
                persistedCache = settings.detectedPathCache
            ).orEmpty()
            return ResolvedIdeTarget(
                id = meta.id,
                name = meta.name,
                kind = meta.kind,
                executable = exe,
                detected = exe.isNotEmpty()
            )
        }

        return parseCustomTargets(settings).find { it.id == targetId }
    }

    private fun parseCustomTargets(settings: SwitcherSettingsState): List<ResolvedIdeTarget> {
        val list = mutableListOf<ResolvedIdeTarget>()
        settings.customTargetsRaw.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .forEachIndexed { idx, line ->
                val parts = line.split("|").map { it.trim() }
                if (parts.size >= 3 && parts[0].isNotEmpty() && parts[2].isNotEmpty()) {
                    val kind = if (parts[1].equals("jetbrains", ignoreCase = true)) {
                        IdeKind.JETBRAINS
                    } else {
                        IdeKind.VSCODE
                    }
                    list.add(
                        ResolvedIdeTarget(
                            id = "custom-$idx",
                            name = parts[0],
                            kind = kind,
                            executable = parts[2],
                            detected = true
                        )
                    )
                }
            }
        return list
    }

    fun resolveAllTargets(settings: SwitcherSettingsState): List<ResolvedIdeTarget> {
        val list = mutableListOf<ResolvedIdeTarget>()

        for (meta in BuiltinIdeRegistry.targets) {
            val exe = IdeDetector.resolveExecutable(
                meta = meta,
                configuredPath = settings.getPathFor(meta.id),
                persistedCache = settings.detectedPathCache
            ).orEmpty()
            list.add(
                ResolvedIdeTarget(
                    id = meta.id,
                    name = meta.name,
                    kind = meta.kind,
                    executable = exe,
                    detected = exe.isNotEmpty()
                )
            )
        }

        list.addAll(parseCustomTargets(settings))
        return list
    }

    fun collectJumpContext(e: AnActionEvent, settings: SwitcherSettingsState): JumpContext? {
        val project = e.project
        val editor = e.getData(CommonDataKeys.EDITOR)
        val virtualFile = e.getData(CommonDataKeys.VIRTUAL_FILE)

        val projectRoot = project?.basePath?.let { java.io.File(it).path }

        var filePath: String? = null
        var line: Int? = null
        var column: Int? = null
        var handoff: JumpHandoffPayload? = null

        if (virtualFile != null && !virtualFile.isDirectory) {
            if (virtualFile.isInLocalFileSystem) {
                filePath = java.io.File(virtualFile.path).path
                if (editor != null) {
                    val doc = editor.document
                    if (settings.autoSaveBeforeSwitch) {
                        FileDocumentManager.getInstance().saveDocument(doc)
                    }
                    val pos = editor.caretModel.logicalPosition
                    line = pos.line
                    column = pos.column
                    if (doc.lineCount > 0) {
                        val safeLine = pos.line.coerceIn(0, doc.lineCount - 1)
                        val lineText = getLineText(doc, safeLine)
                        val prevLine = if (safeLine > 0) getLineText(doc, safeLine - 1) else ""
                        val nextLine = if (safeLine + 1 < doc.lineCount) getLineText(doc, safeLine + 1) else ""
                        handoff = JumpHandoffPayload(
                            filePath = filePath,
                            line = safeLine,
                            column = pos.column.coerceAtLeast(0),
                            totalLines = doc.lineCount,
                            lineText = lineText,
                            prevLine = prevLine,
                            nextLine = nextLine
                        )
                    }
                }
            } else if (!projectRoot.isNullOrBlank()) {
                setStatusTip(project, "IDE Switcher: 当前为非本地视图（如只读/反编译/Diff 视图），已降级为打开项目根目录")
            }
        }

        if (filePath.isNullOrBlank() && projectRoot.isNullOrBlank()) {
            Messages.showWarningDialog(
                project,
                "未检测到本地文件或已打开的项目根目录。",
                "IDE Switcher"
            )
            return null
        }

        return JumpContext(
            projectRoot = projectRoot,
            filePath = filePath,
            zeroBasedLine = line,
            zeroBasedColumn = column,
            openProjectWithFile = settings.openProjectWithFile,
            handoff = handoff
        )
    }

    private fun getLineText(doc: com.intellij.openapi.editor.Document, lineIndex: Int): String {
        val start = doc.getLineStartOffset(lineIndex)
        val end = doc.getLineEndOffset(lineIndex)
        return doc.charsSequence.subSequence(start, end).toString()
    }

    private fun setStatusTip(project: Project?, text: String) {
        if (project == null) return
        ApplicationManager.getApplication().invokeLater {
            WindowManager.getInstance().getStatusBar(project)?.info = text
        }
    }

    /**
     * 在当前后台线程直接执行跳转（供已在 Task.Backgroundable 中的 Action 调用，避免嵌套双层后台任务）。
     */
    fun executeJumpInBackground(
        project: Project?,
        target: ResolvedIdeTarget,
        context: JumpContext,
        indicator: ProgressIndicator? = null
    ) {
        val resourceKey = context.filePath ?: context.projectRoot ?: ""
        if (cooldown.shouldThrottle(target.id, resourceKey)) {
            setStatusTip(project, "IDE Switcher: 正在启动 ${target.name}，请稍候...")
            return
        }

        val settings = SwitcherSettingsState.getInstance()
        val exePath = target.executable

        if (exePath.isBlank()) {
            ApplicationManager.getApplication().invokeLater {
                val descriptor = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                    .withTitle("选择 ${target.name} 可执行文件")
                    .withDescription("未自动探测到 ${target.name}，请手动选择其 .exe 文件（将自动记住）")
                val chosen = FileChooser.chooseFile(descriptor, project, null) ?: return@invokeLater
                val pickedPath = chosen.path
                settings.setPathFor(target.id, pickedPath)
                IdeDetector.clearCache()
                launchInBackground(project, target.copy(executable = pickedPath, detected = true), context)
            }
            return
        }

        indicator?.text = "正在打开 ${target.name}..."
        launchNow(project, target, context)
    }

    /**
     * 执行跳转（供 EDT/Popup 回调调用）：自动派发到后台线程，零 UI 阻塞。
     */
    fun executeJump(project: Project?, target: ResolvedIdeTarget, context: JumpContext) {
        val resourceKey = context.filePath ?: context.projectRoot ?: ""
        if (cooldown.shouldThrottle(target.id, resourceKey)) {
            setStatusTip(project, "IDE Switcher: 正在启动 ${target.name}，请稍候...")
            return
        }

        val settings = SwitcherSettingsState.getInstance()
        val exePath = target.executable

        if (exePath.isBlank()) {
            ApplicationManager.getApplication().invokeLater {
                val descriptor = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                    .withTitle("选择 ${target.name} 可执行文件")
                    .withDescription("未自动探测到 ${target.name}，请手动选择其 .exe 文件（将自动记住）")
                val chosen = FileChooser.chooseFile(descriptor, project, null) ?: return@invokeLater
                val pickedPath = chosen.path
                settings.setPathFor(target.id, pickedPath)
                IdeDetector.clearCache()
                launchInBackground(project, target.copy(executable = pickedPath, detected = true), context)
            }
            return
        }

        launchInBackground(project, target, context)
    }

    private fun launchInBackground(project: Project?, target: ResolvedIdeTarget, context: JumpContext) {
        ProgressManager.getInstance().run(object : Task.Backgroundable(
            project,
            "IDE Switcher: 正在启动 ${target.name}...",
            false
        ) {
            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                indicator.text = "正在打开 ${target.name}..."
                launchNow(project, target, context)
            }
        })
    }

    private fun launchNow(project: Project?, target: ResolvedIdeTarget, context: JumpContext) {
        val settings = SwitcherSettingsState.getInstance()
        val meta = BuiltinIdeRegistry.targets.find { it.id == target.id }
        // 写入通用跨 IDE 握手文件（供对端在 Notebook 等非标准文本视图中精准定位）
        context.handoff?.let { JumpHandoff.write(it.copy(timestamp = System.currentTimeMillis())) }
        val spec = IdeLauncher.buildLaunchSpec(
            kind = target.kind,
            executable = target.executable,
            context = context,
            exeNames = meta?.exeNames ?: emptyList()
        )
        val projectName = context.projectRoot?.let { java.io.File(it).name }
        try {
            IdeLauncher.launch(spec, projectName)
            settings.recordLastUsedTarget(target.id, context.projectRoot)
            setStatusTip(project, "IDE Switcher: 正在打开 ${target.name}...")
        } catch (ex: Exception) {
            ApplicationManager.getApplication().invokeLater {
                Messages.showErrorDialog(
                    project,
                    "启动 ${target.name} 失败：${ex.message}",
                    "IDE Switcher"
                )
            }
        }
    }
}
