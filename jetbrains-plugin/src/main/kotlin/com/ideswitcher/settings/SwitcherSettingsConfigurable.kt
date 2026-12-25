package com.ideswitcher.settings

import com.ideswitcher.core.BuiltinIdeRegistry
import com.ideswitcher.core.IdeDetector
import com.intellij.ide.DataManager
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.options.ex.Settings
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.ToolbarDecorator
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.TopGap
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.table.JBTable
import java.awt.Dimension
import javax.swing.JComponent
import javax.swing.ListSelectionModel
import javax.swing.table.AbstractTableModel

class SwitcherSettingsConfigurable : Configurable {

    private data class TargetOption(val id: String, val label: String)
    private data class CustomTargetRow(var name: String, var kind: String, var executable: String)

    private val targetOptions = listOf(
        TargetOption("antigravity", "Antigravity IDE"),
        TargetOption("cursor", "Cursor"),
        TargetOption("vscode", "VS Code"),
        TargetOption("workbuddy", "WorkBuddy"),
        TargetOption("lastUsed", "上次使用的 IDE（按项目记住）")
    )

    private val defaultTargetCombo = ComboBox(targetOptions.toTypedArray()).apply {
        renderer = SimpleListCellRenderer.create("") { it.label }
    }

    private val autoSaveCheck = JBCheckBox("跳转前自动保存当前文件（推荐）")
    private val openProjectCheck = JBCheckBox("跳转时同时打开项目根目录（避免只打开孤立单文件）")
    private val showToolbarCheck = JBCheckBox("在主工具栏右上角显示一键跳转图标按钮")

    private val antigravityField = createPathField()
    private val cursorField = createPathField()
    private val vscodeField = createPathField()
    private val workbuddyField = createPathField()

    private val customTableModel = CustomTargetsTableModel()
    private val customTable = JBTable(customTableModel).apply {
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION)
        setShowGrid(false)
        emptyText.text = "暂无自定义外部 IDE，点击左上角 + 添加（如 Windsurf、Trae 等）"
        preferredScrollableViewportSize = Dimension(480, 120)
    }

    private var rootPanel: JComponent? = null

    private fun createPathField(): TextFieldWithBrowseButton {
        return TextFieldWithBrowseButton().also(::attachSingleFileChooser)
    }

    private companion object {
        fun attachSingleFileChooser(field: TextFieldWithBrowseButton) {
            val descriptor = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
            field.addActionListener {
                FileChooser.chooseFile(descriptor, null, null) { file ->
                    field.text = file.presentableUrl
                }
            }
        }
    }

    override fun getDisplayName(): String = "IDE Switcher"

    override fun createComponent(): JComponent {
        val tablePanel = ToolbarDecorator.createDecorator(customTable)
            .setAddAction {
                val dialog = CustomTargetDialog(null)
                if (dialog.showAndGet()) {
                    customTableModel.addRow(dialog.getResult())
                }
            }
            .setEditAction {
                val idx = customTable.selectedRow
                if (idx in 0 until customTableModel.rowCount) {
                    val dialog = CustomTargetDialog(customTableModel.getRow(idx))
                    if (dialog.showAndGet()) {
                        customTableModel.updateRow(idx, dialog.getResult())
                    }
                }
            }
            .setRemoveAction {
                val idx = customTable.selectedRow
                if (idx in 0 until customTableModel.rowCount) {
                    customTableModel.removeRow(idx)
                }
            }
            .disableUpDownActions()
            .createPanel()

        val hasCustomRows = parseCustomTargets(SwitcherSettingsState.getInstance().customTargetsRaw).isNotEmpty()

        val ui = panel {
            group("常规设置") {
                row("一键跳转默认目标:") {
                    cell(defaultTargetCombo)
                        .comment("按下快捷键一键跳转时优先打开的目标 IDE")
                }
                row {
                    cell(autoSaveCheck)
                }
                row {
                    cell(openProjectCheck)
                }
                row {
                    cell(showToolbarCheck)
                }
                row {
                    link("前往 Keymap 修改快捷键（默认 Ctrl+Alt+1 一键跳转 / Ctrl+Alt+2 选择目标）") {
                        openKeymapSettings()
                    }
                }.topGap(TopGap.SMALL)
            }

            group("内置 IDE 路径") {
                row("Antigravity IDE:") {
                    cell(antigravityField).align(AlignX.FILL)
                }
                row("Cursor:") {
                    cell(cursorField).align(AlignX.FILL)
                }
                row("VS Code:") {
                    cell(vscodeField).align(AlignX.FILL)
                }
                row("WorkBuddy:") {
                    cell(workbuddyField).align(AlignX.FILL)
                }
                row {
                    button("重新探测本机路径") {
                        refreshDetectedPlaceholders(forceRedetect = true)
                    }
                    val detectHint = if (SystemInfo.isWindows) {
                        "路径留空时自动从 PATH 与 Windows 注册表探测，灰色文字为当前探测结果。"
                    } else {
                        "路径留空时自动从 PATH 与常见安装目录探测，灰色文字为当前探测结果。"
                    }
                    comment(detectHint)
                }
            }

            collapsibleGroup("自定义外部 IDE（可选）") {
                row {
                    cell(tablePanel).align(AlignX.FILL)
                }
                row {
                    comment("支持扩展任意兼容 CLI 参数的外部编辑器：vscode 风格使用 --goto，jetbrains 风格使用 --line/--column。")
                }
            }.apply {
                expanded = hasCustomRows
            }
        }

        rootPanel = ui
        reset()
        refreshDetectedPlaceholders(forceRedetect = false)
        return ui
    }

    private fun openKeymapSettings() {
        val panel = rootPanel
        val settings = panel?.let { Settings.KEY.getData(DataManager.getInstance().getDataContext(it)) }
        val keymapConfigurable = settings?.find("preferences.keymap")
        if (settings != null && keymapConfigurable != null) {
            settings.select(keymapConfigurable, "IDE Switcher")
        } else {
            ShowSettingsUtil.getInstance().showSettingsDialog(null, "Keymap")
        }
    }

    private fun setEmptyPlaceholder(field: TextFieldWithBrowseButton, text: String) {
        val tf = field.textField
        if (tf is JBTextField) {
            tf.emptyText.text = text
        }
    }

    private fun refreshDetectedPlaceholders(forceRedetect: Boolean) {
        val settings = SwitcherSettingsState.getInstance()
        val fieldMap = mapOf(
            "antigravity" to antigravityField,
            "cursor" to cursorField,
            "vscode" to vscodeField,
            "workbuddy" to workbuddyField
        )

        if (forceRedetect) {
            settings.detectedPathCache.clear()
            IdeDetector.clearCache()
            fieldMap.values.forEach { setEmptyPlaceholder(it, "正在探测本机安装路径...") }
        } else {
            // 先立即显示已有缓存，避免界面闪烁
            for ((id, field) in fieldMap) {
                val cached = settings.detectedPathCache[id]
                if (!cached.isNullOrBlank()) {
                    setEmptyPlaceholder(field, "自动探测：$cached")
                } else {
                    setEmptyPlaceholder(field, "正在探测本机安装路径...")
                }
            }
        }

        val modality = ModalityState.current()
        ApplicationManager.getApplication().executeOnPooledThread {
            val resolvedMap = mutableMapOf<String, String>()
            for (meta in BuiltinIdeRegistry.targets) {
                val cached = if (forceRedetect) null else settings.detectedPathCache[meta.id]
                val found = if (!cached.isNullOrBlank()) {
                    cached
                } else {
                    IdeDetector.resolveExecutable(meta, null)?.also {
                        settings.detectedPathCache[meta.id] = it
                    }
                }
                if (!found.isNullOrBlank()) {
                    resolvedMap[meta.id] = found
                }
            }

            ApplicationManager.getApplication().invokeLater({
                for ((id, field) in fieldMap) {
                    val detected = resolvedMap[id]
                    if (!detected.isNullOrBlank()) {
                        setEmptyPlaceholder(field, "自动探测：$detected")
                    } else {
                        setEmptyPlaceholder(field, "未自动探测到，点击右侧图标手动选择 .exe")
                    }
                }
            }, modality)
        }
    }

    private fun selectedDefaultTargetId(): String {
        return (defaultTargetCombo.selectedItem as? TargetOption)?.id ?: "antigravity"
    }

    override fun isModified(): Boolean {
        val s = SwitcherSettingsState.getInstance()
        return selectedDefaultTargetId() != s.defaultTarget ||
            autoSaveCheck.isSelected != s.autoSaveBeforeSwitch ||
            openProjectCheck.isSelected != s.openProjectWithFile ||
            showToolbarCheck.isSelected != s.showToolbarButton ||
            antigravityField.text.trim() != s.antigravityPath ||
            cursorField.text.trim() != s.cursorPath ||
            vscodeField.text.trim() != s.vscodePath ||
            workbuddyField.text.trim() != s.workbuddyPath ||
            serializeCustomTargets(customTableModel.getRows()) != s.customTargetsRaw.trim()
    }

    override fun apply() {
        val s = SwitcherSettingsState.getInstance()
        s.defaultTarget = selectedDefaultTargetId()
        s.autoSaveBeforeSwitch = autoSaveCheck.isSelected
        s.openProjectWithFile = openProjectCheck.isSelected
        s.showToolbarButton = showToolbarCheck.isSelected
        s.antigravityPath = antigravityField.text.trim()
        s.cursorPath = cursorField.text.trim()
        s.vscodePath = vscodeField.text.trim()
        s.workbuddyPath = workbuddyField.text.trim()
        s.customTargetsRaw = serializeCustomTargets(customTableModel.getRows())
        s.detectedPathCache.clear()
        IdeDetector.clearCache()
    }

    override fun reset() {
        val s = SwitcherSettingsState.getInstance()
        val matched = targetOptions.find { it.id == s.defaultTarget } ?: targetOptions.first()
        defaultTargetCombo.selectedItem = matched
        autoSaveCheck.isSelected = s.autoSaveBeforeSwitch
        openProjectCheck.isSelected = s.openProjectWithFile
        showToolbarCheck.isSelected = s.showToolbarButton
        antigravityField.text = s.antigravityPath
        cursorField.text = s.cursorPath
        vscodeField.text = s.vscodePath
        workbuddyField.text = s.workbuddyPath
        customTableModel.setRows(parseCustomTargets(s.customTargetsRaw))
    }

    private fun parseCustomTargets(raw: String): List<CustomTargetRow> {
        return raw.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val parts = line.split("|").map { it.trim() }
                if (parts.size >= 3 && parts[0].isNotEmpty() && parts[2].isNotEmpty()) {
                    val kind = if (parts[1].equals("jetbrains", ignoreCase = true)) "jetbrains" else "vscode"
                    CustomTargetRow(parts[0], kind, parts[2])
                } else {
                    null
                }
            }
    }

    private fun serializeCustomTargets(rows: List<CustomTargetRow>): String {
        return rows.joinToString("\n") { "${it.name}|${it.kind}|${it.executable}" }
    }

    private class CustomTargetsTableModel : AbstractTableModel() {
        private val columns = arrayOf("名称", "CLI 风格", "可执行文件路径")
        private val rows = mutableListOf<CustomTargetRow>()

        fun setRows(newRows: List<CustomTargetRow>) {
            rows.clear()
            rows.addAll(newRows.map { it.copy() })
            fireTableDataChanged()
        }

        fun getRows(): List<CustomTargetRow> = rows.map { it.copy() }
        fun getRow(index: Int): CustomTargetRow = rows[index].copy()

        fun addRow(row: CustomTargetRow) {
            rows.add(row)
            fireTableRowsInserted(rows.size - 1, rows.size - 1)
        }

        fun updateRow(index: Int, row: CustomTargetRow) {
            rows[index] = row
            fireTableRowsUpdated(index, index)
        }

        fun removeRow(index: Int) {
            rows.removeAt(index)
            fireTableRowsDeleted(index, index)
        }

        override fun getRowCount(): Int = rows.size
        override fun getColumnCount(): Int = columns.size
        override fun getColumnName(column: Int): String = columns[column]

        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
            val row = rows[rowIndex]
            return when (columnIndex) {
                0 -> row.name
                1 -> row.kind
                2 -> row.executable
                else -> ""
            }
        }
    }

    private class CustomTargetDialog(initial: CustomTargetRow?) : DialogWrapper(true) {
        private val nameField = JBTextField(initial?.name.orEmpty(), 28)
        private val kindCombo = ComboBox(arrayOf("vscode", "jetbrains")).apply {
            selectedItem = initial?.kind ?: "vscode"
        }
        private val exeField = TextFieldWithBrowseButton().apply {
            text = initial?.executable.orEmpty()
            attachSingleFileChooser(this)
        }

        init {
            title = if (initial == null) "添加自定义外部 IDE" else "编辑自定义外部 IDE"
            init()
        }

        override fun createCenterPanel(): JComponent = panel {
            row("名称:") {
                cell(nameField).align(AlignX.FILL)
            }
            row("CLI 风格:") {
                cell(kindCombo).comment("vscode 使用 --goto；jetbrains 使用 --line/--column")
            }
            row("可执行文件:") {
                cell(exeField).align(AlignX.FILL)
            }
        }.apply {
            preferredSize = Dimension(460, 140)
        }

        override fun doValidate() = when {
            nameField.text.trim().isEmpty() -> com.intellij.openapi.ui.ValidationInfo("请输入 IDE 名称", nameField)
            exeField.text.trim().isEmpty() -> com.intellij.openapi.ui.ValidationInfo("请选择或输入可执行文件路径", exeField)
            else -> null
        }

        fun getResult(): CustomTargetRow = CustomTargetRow(
            name = nameField.text.trim().replace("|", " "),
            kind = (kindCombo.selectedItem as? String) ?: "vscode",
            executable = exeField.text.trim()
        )
    }
}
