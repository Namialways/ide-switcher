package com.ideswitcher.core

import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class LaunchSpec(
    val command: String,
    val args: List<String>
)

/**
 * 短时间防连按冷却锁：仅在 cooldownMs 内拦截“同一目标 IDE + 同一文件/项目”的重复触发，
 * 换文件或换目标 IDE 会立即放行。
 */
class LaunchCooldown(private val cooldownMs: Long = 1500L) {
    private val lastTriggeredAt = ConcurrentHashMap<String, Long>()

    fun shouldThrottle(targetId: String, resourceKey: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (lastTriggeredAt.size > 64) {
            lastTriggeredAt.entries.removeIf { (_, ts) -> nowMs - ts >= cooldownMs }
        }
        val key = "$targetId::$resourceKey"
        val prev = lastTriggeredAt[key]
        if (prev != null && nowMs - prev < cooldownMs) {
            return true
        }
        lastTriggeredAt[key] = nowMs
        return false
    }
}

object IdeLauncher {

    fun toOneBased(zeroBased: Int?): Int {
        if (zeroBased == null || zeroBased < 0) return 1
        return zeroBased + 1
    }

    fun buildLaunchSpec(
        kind: IdeKind,
        executable: String,
        context: JumpContext,
        exeNames: List<String> = emptyList()
    ): LaunchSpec {
        val resolved = IdeDetector.preferNativeExe(executable, exeNames)
        val args = mutableListOf<String>()

        if (kind == IdeKind.VSCODE) {
            if (context.openProjectWithFile && !context.projectRoot.isNullOrBlank()) {
                args.add(context.projectRoot)
            }
            if (!context.filePath.isNullOrBlank()) {
                val line = toOneBased(context.zeroBasedLine)
                val col = toOneBased(context.zeroBasedColumn)
                args.add("--goto")
                args.add("${context.filePath}:$line:$col")
            } else if (!context.openProjectWithFile && !context.projectRoot.isNullOrBlank()) {
                args.add(context.projectRoot)
            }
        } else {
            if (context.openProjectWithFile && !context.projectRoot.isNullOrBlank()) {
                args.add(context.projectRoot)
            }
            if (!context.filePath.isNullOrBlank()) {
                val line = toOneBased(context.zeroBasedLine)
                val col = toOneBased(context.zeroBasedColumn)
                args.add("--line")
                args.add(line.toString())
                args.add("--column")
                args.add(col.toString())
                args.add(context.filePath)
            } else if (!context.openProjectWithFile && !context.projectRoot.isNullOrBlank()) {
                args.add(context.projectRoot)
            }
        }

        val lower = resolved.lowercase()
        val isBatch = IdeDetector.isWindows() && (lower.endsWith(".cmd") || lower.endsWith(".bat"))
        if (isBatch) {
            val comSpec = System.getenv("ComSpec") ?: "cmd.exe"
            return LaunchSpec(
                command = comSpec,
                args = listOf("/d", "/c", resolved) + args
            )
        }

        return LaunchSpec(command = resolved, args = args)
    }

    fun launch(spec: LaunchSpec) {
        val nullDevice = File(if (IdeDetector.isWindows()) "NUL" else "/dev/null")
        val pb = ProcessBuilder(listOf(spec.command) + spec.args)
            .redirectInput(ProcessBuilder.Redirect.from(nullDevice))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)

        val exeFile = File(spec.command)
        if (exeFile.parentFile?.isDirectory == true) {
            pb.directory(exeFile.parentFile)
        }

        // 启动完全脱离管道的独立进程，彻底避免 Electron 目标应用写日志触发 EPIPE: broken pipe
        pb.start()
    }
}
