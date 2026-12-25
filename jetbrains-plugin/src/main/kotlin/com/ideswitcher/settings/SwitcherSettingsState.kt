package com.ideswitcher.settings

import com.intellij.openapi.Disposable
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
class SwitcherSettingsState : PersistentStateComponent<SwitcherSettingsState>, Disposable {

    /** "lastUsed" | "antigravity" | "cursor" | "vscode" | "workbuddy" */
    var defaultTarget: String = "antigravity"
    var lastUsedTarget: String = ""
    /** 按项目根目录记住上次成功跳转的目标 IDE */
    var lastUsedTargetByProject: MutableMap<String, String> = mutableMapOf()
    var autoSaveBeforeSwitch: Boolean = true
    var openProjectWithFile: Boolean = true
    var showToolbarButton: Boolean = true

    var antigravityPath: String = ""
    var cursorPath: String = ""
    var vscodePath: String = ""
    var workbuddyPath: String = ""

    /** 自定义目标，格式：每行 `名称|vscode或jetbrains|可执行文件路径` */
    var customTargetsRaw: String = ""

    /** 自动探测到的可执行路径持久化缓存（重启 IDE 后 1ms 命中，路径失效会自动重探） */
    var detectedPathCache: MutableMap<String, String> = mutableMapOf()

    fun getPathFor(id: String): String = when (id) {
        "antigravity" -> antigravityPath
        "cursor" -> cursorPath
        "vscode" -> vscodePath
        "workbuddy" -> workbuddyPath
        else -> ""
    }

    fun setPathFor(id: String, path: String) {
        when (id) {
            "antigravity" -> antigravityPath = path
            "cursor" -> cursorPath = path
            "vscode" -> vscodePath = path
            "workbuddy" -> workbuddyPath = path
        }
    }

    private fun normalizeProjectKey(projectRoot: String?): String? {
        val raw = projectRoot?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val normalized = java.io.File(raw).path.trimEnd('/', '\\')
        return if (System.getProperty("os.name").lowercase().contains("win")) {
            normalized.lowercase()
        } else {
            normalized
        }
    }

    fun getLastUsedTargetForProject(projectRoot: String?): String {
        val key = normalizeProjectKey(projectRoot)
        if (key != null) {
            val perProject = lastUsedTargetByProject[key]
            if (!perProject.isNullOrBlank()) return perProject
        }
        return lastUsedTarget
    }

    fun recordLastUsedTarget(targetId: String, projectRoot: String?) {
        lastUsedTarget = targetId
        val key = normalizeProjectKey(projectRoot) ?: return
        lastUsedTargetByProject[key] = targetId
        if (lastUsedTargetByProject.size > 100) {
            val oldest = lastUsedTargetByProject.keys.firstOrNull()
            if (oldest != null) lastUsedTargetByProject.remove(oldest)
        }
    }

    override fun getState(): SwitcherSettingsState = this

    override fun loadState(state: SwitcherSettingsState) {
        XmlSerializerUtil.copyBean(state, this)
    }

    override fun dispose() {
        // 作为插件应用级父 Disposable，动态卸载时自动释放绑定的 Alarm 等资源
    }

    companion object {
        fun getInstance(): SwitcherSettingsState =
            ApplicationManager.getApplication().getService(SwitcherSettingsState::class.java)
    }
}
