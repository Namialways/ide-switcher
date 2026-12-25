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

    fun launch(spec: LaunchSpec, activateProjectName: String? = null) {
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
        activateWindowOnWindows(spec.command, activateProjectName)
    }

    /**
     * Windows 窗口前台激活辅助：
     * 目标 IDE 已打开时系统常限制后台进程抢占焦点而只在任务栏闪烁，
     * 启动后异步轻量前置匹配主窗口（优先匹配项目名），失败静默忽略。
     */
    private fun activateWindowOnWindows(executablePath: String, projectName: String?) {
        if (!IdeDetector.isWindows()) return
        val procName = File(executablePath).nameWithoutExtension.trim()
        if (procName.isEmpty() || procName.equals("cmd", ignoreCase = true)) return

        val escapedProc = procName.replace("'", "''")
        val escapedProject = (projectName ?: "").replace("'", "''")
        val psScript = """
            ${'$'}targetName = '$escapedProc'
            ${'$'}projHint = '$escapedProject'
            ${'$'}procs = @(Get-Process -Name ${'$'}targetName -ErrorAction SilentlyContinue | Where-Object { ${'$'}_.MainWindowHandle -ne 0 })
            if (${'$'}procs.Count -eq 0) { exit 0 }
            ${'$'}target = ${'$'}null
            if (${'$'}projHint) { ${'$'}target = ${'$'}procs | Where-Object { ${'$'}_.MainWindowTitle -like "*${'$'}projHint*" } | Select-Object -First 1 }
            if (-not ${'$'}target) { ${'$'}target = ${'$'}procs | Select-Object -First 1 }
            ${'$'}hwnd = ${'$'}target.MainWindowHandle
            Add-Type -MemberDefinition '[DllImport("user32.dll")] public static extern bool ShowWindowAsync(IntPtr hWnd, int nCmdShow); [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hWnd); [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr hWnd);' -Name Win32Focus -Namespace IdeSwitcher -ErrorAction SilentlyContinue | Out-Null
            if ([IdeSwitcher.Win32Focus]::IsIconic(${'$'}hwnd)) { [IdeSwitcher.Win32Focus]::ShowWindowAsync(${'$'}hwnd, 9) | Out-Null }
            [IdeSwitcher.Win32Focus]::SetForegroundWindow(${'$'}hwnd) | Out-Null
        """.trimIndent()

        Thread({
            try {
                Thread.sleep(350)
                val nullDevice = File("NUL")
                val proc = ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", psScript
                )
                    .redirectInput(ProcessBuilder.Redirect.from(nullDevice))
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                if (!proc.waitFor(3500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    proc.destroyForcibly()
                }
            } catch (_: Exception) {
                // 静默忽略，不影响主流程
            }
        }, "ide-switcher-win-focus").apply {
            isDaemon = true
            start()
        }
    }
}
