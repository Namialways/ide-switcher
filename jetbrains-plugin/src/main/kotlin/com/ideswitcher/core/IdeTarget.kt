package com.ideswitcher.core

enum class IdeKind {
    VSCODE,
    JETBRAINS
}

data class BuiltinIdeMeta(
    val id: String,
    val name: String,
    val kind: IdeKind,
    val pathCommands: List<String>,
    val registryPattern: Regex,
    val exeNames: List<String>
)

data class ResolvedIdeTarget(
    val id: String,
    val name: String,
    val kind: IdeKind,
    val executable: String,
    val detected: Boolean
)

data class JumpContext(
    val projectRoot: String?,
    val filePath: String?,
    val zeroBasedLine: Int?,
    val zeroBasedColumn: Int?,
    val openProjectWithFile: Boolean,
    val handoff: JumpHandoffPayload? = null
)

object BuiltinIdeRegistry {
    val targets: List<BuiltinIdeMeta> = listOf(
        BuiltinIdeMeta(
            id = "antigravity",
            name = "Antigravity IDE",
            kind = IdeKind.VSCODE,
            pathCommands = listOf("antigravity-ide", "antigravity"),
            registryPattern = Regex("Antigravity IDE", RegexOption.IGNORE_CASE),
            exeNames = listOf("Antigravity IDE.exe", "Antigravity.exe")
        ),
        BuiltinIdeMeta(
            id = "cursor",
            name = "Cursor",
            kind = IdeKind.VSCODE,
            pathCommands = listOf("cursor"),
            registryPattern = Regex("^Cursor\\b", RegexOption.IGNORE_CASE),
            exeNames = listOf("Cursor.exe")
        ),
        BuiltinIdeMeta(
            id = "vscode",
            name = "VS Code",
            kind = IdeKind.VSCODE,
            pathCommands = listOf("code"),
            registryPattern = Regex("Visual Studio Code", RegexOption.IGNORE_CASE),
            exeNames = listOf("Code.exe")
        ),
        BuiltinIdeMeta(
            id = "workbuddy",
            name = "WorkBuddy",
            kind = IdeKind.VSCODE,
            pathCommands = listOf("workbuddy"),
            registryPattern = Regex("WorkBuddy", RegexOption.IGNORE_CASE),
            exeNames = listOf("WorkBuddy.exe")
        )
    )
}
