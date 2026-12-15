package com.ideswitcher.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.util.xmlb.XmlSerializerUtil

@Service(Service.Level.APP)
@State(
    name = "IdeSwitcherSettings",
    storages = [Storage("ide-switcher.xml")]
)
class SwitcherSettingsState : PersistentStateComponent<SwitcherSettingsState> {

    /** "lastUsed" | "antigravity" | "cursor" | "vscode" */
    var defaultTarget: String = "antigravity"
    var lastUsedTarget: String = ""
    var autoSaveBeforeSwitch: Boolean = true
    var openProjectWithFile: Boolean = true

    var antigravityPath: String = ""
    var cursorPath: String = ""
    var vscodePath: String = ""

    /** 自定义目标，格式：每行 `名称|vscode或jetbrains|可执行文件路径` */
    var customTargetsRaw: String = ""

    /** 自动探测到的可执行路径持久化缓存（重启 IDE 后 1ms 命中，路径失效会自动重探） */
    var detectedPathCache: MutableMap<String, String> = mutableMapOf()

    fun getPathFor(id: String): String = when (id) {
        "antigravity" -> antigravityPath
        "cursor" -> cursorPath
        "vscode" -> vscodePath
        else -> ""
    }

    fun setPathFor(id: String, path: String) {
        when (id) {
            "antigravity" -> antigravityPath = path
            "cursor" -> cursorPath = path
            "vscode" -> vscodePath = path
        }
    }

    override fun getState(): SwitcherSettingsState = this

    override fun loadState(state: SwitcherSettingsState) {
        XmlSerializerUtil.copyBean(state, this)
    }

    companion object {
        fun getInstance(): SwitcherSettingsState =
            ApplicationManager.getApplication().getService(SwitcherSettingsState::class.java)
    }
}
