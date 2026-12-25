package com.ideswitcher.core

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object IdeDetector {

    private data class RegistryEntry(
        val displayName: String,
        val installLocation: String,
        val displayIcon: String
    )

    @Volatile
    private var registryCache: List<RegistryEntry>? = null

    /** 会话内负缓存：本机未安装的 IDE 不再重复拉起 where.exe / powershell.exe */
    private val notFoundSessionCache: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun clearCache() {
        registryCache = null
        notFoundSessionCache.clear()
    }

    fun isWindows(): Boolean = System.getProperty("os.name").lowercase().contains("win")

    fun isMac(): Boolean = System.getProperty("os.name").lowercase().contains("mac")

    /**
     * 若路径在 Windows 下不是 .exe（如 .cmd/.bat 或无后缀的 POSIX shell 包装脚本），
     * 尽量解析其同级或上级的真实 .exe 路径，避免 error=193 与黑框闪烁。
     */
    fun preferNativeExe(executablePath: String, exeNames: List<String> = emptyList()): String {
        if (!isWindows()) return executablePath
        val lower = executablePath.lowercase()
        if (lower.endsWith(".exe")) return executablePath

        val file = File(executablePath)
        val dir = file.parentFile ?: return executablePath
        val base = file.nameWithoutExtension
        val candidates = exeNames + listOf("${base}64.exe", "$base.exe")

        val searchDirs = listOfNotNull(
            dir,
            dir.parentFile,
            dir.parentFile?.parentFile?.parentFile
        )
        for (searchDir in searchDirs) {
            for (name in candidates) {
                val candidate = File(searchDir, name)
                if (candidate.isFile) {
                    return candidate.absolutePath
                }
            }
        }
        // 若传入无后缀 POSIX 脚本且同目录有 .cmd/.bat，退而使用 .cmd/.bat
        if (!lower.endsWith(".cmd") && !lower.endsWith(".bat")) {
            for (ext in listOf(".cmd", ".bat")) {
                val batch = File(dir, "$base$ext")
                if (batch.isFile) {
                    return batch.absolutePath
                }
            }
        }
        return executablePath
    }

    fun resolveExecutable(
        meta: BuiltinIdeMeta,
        configuredPath: String?,
        persistedCache: MutableMap<String, String>? = null
    ): String? {
        // 1. 用户手动配置优先
        val trimmed = configuredPath?.trim().orEmpty()
        if (trimmed.isNotEmpty()) {
            notFoundSessionCache.remove(meta.id)
            return preferNativeExe(trimmed, meta.exeNames)
        }

        // 2. 持久化探测缓存（文件仍存在则 1ms 命中，升级换目录导致失效则自动回退重探）
        val cached = persistedCache?.get(meta.id)?.trim().orEmpty()
        if (cached.isNotEmpty() && File(cached).isFile) {
            notFoundSessionCache.remove(meta.id)
            return preferNativeExe(cached, meta.exeNames)
        }

        // 2.5 会话内负缓存：本机未安装的 IDE 不再重复拉起子进程
        if (notFoundSessionCache.contains(meta.id)) {
            return null
        }

        fun remember(found: String): String {
            val native = preferNativeExe(found, meta.exeNames)
            notFoundSessionCache.remove(meta.id)
            persistedCache?.put(meta.id, native)
            return native
        }

        // 3. PATH 环境变量
        for (cmd in meta.pathCommands) {
            val found = findInPath(cmd)
            if (found != null) {
                return remember(found)
            }
        }

        // 4. Windows Uninstall 注册表探测（精准识别安装到 D:/E: 盘且未加入 PATH 的 IDE）
        if (isWindows()) {
            val regFound = findInWindowsRegistry(meta)
            if (regFound != null) {
                return remember(regFound)
            }

            // 5. LocalAppData\Programs 常见路径兜底
            val localAppData = System.getenv("LOCALAPPDATA")
            if (!localAppData.isNullOrBlank()) {
                val fallbackPaths = when (meta.id) {
                    "antigravity" -> listOf("$localAppData\\Programs\\Antigravity IDE\\Antigravity IDE.exe")
                    "cursor" -> listOf("$localAppData\\Programs\\cursor\\Cursor.exe")
                    "vscode" -> listOf("$localAppData\\Programs\\Microsoft VS Code\\Code.exe")
                    "workbuddy" -> listOf("$localAppData\\Programs\\WorkBuddy\\WorkBuddy.exe")
                    else -> emptyList()
                }
                for (p in fallbackPaths) {
                    if (File(p).isFile) return remember(p)
                }
            }
        } else if (isMac()) {
            val macPaths = when (meta.id) {
                "antigravity" -> listOf(
                    "/Applications/Antigravity IDE.app/Contents/Resources/app/bin/antigravity",
                    "/Applications/Antigravity.app/Contents/Resources/app/bin/antigravity"
                )
                "cursor" -> listOf("/Applications/Cursor.app/Contents/Resources/app/bin/cursor")
                "vscode" -> listOf("/Applications/Visual Studio Code.app/Contents/Resources/app/bin/code")
                "workbuddy" -> listOf(
                    "/Applications/WorkBuddy.app/Contents/Resources/app/bin/workbuddy",
                    "/Applications/WorkBuddy.app/Contents/MacOS/WorkBuddy"
                )
                else -> emptyList()
            }
            for (p in macPaths) {
                if (File(p).isFile) return remember(p)
            }
        }

        notFoundSessionCache.add(meta.id)
        return null
    }

    private fun findInPath(command: String): String? {
        return try {
            val finder = if (isWindows()) "where.exe" else "which"
            val proc = ProcessBuilder(finder, command)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            val finished = proc.waitFor(3, TimeUnit.SECONDS)
            if (!finished || proc.exitValue() != 0) {
                proc.destroyForcibly()
                return null
            }
            val candidates = proc.inputStream.bufferedReader().readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && File(it).isFile }
            if (isWindows()) {
                // Windows 下 where.exe 会先返回无后缀 POSIX shell 脚本（如 bin\cursor），必须过滤并优先选 .exe/.cmd/.bat
                val rank = { p: String ->
                    val l = p.lowercase()
                    when {
                        l.endsWith(".exe") -> 0
                        l.endsWith(".cmd") -> 1
                        l.endsWith(".bat") -> 2
                        else -> 99
                    }
                }
                candidates.filter { rank(it) < 99 }.minByOrNull(rank)
            } else {
                candidates.firstOrNull()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadWindowsRegistry(): List<RegistryEntry> {
        registryCache?.let { return it }
        if (!isWindows()) return emptyList()

        val ps = """
            ${'$'}paths = @(
              'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*',
              'HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*',
              'HKLM:\Software\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\*'
            )
            Get-ItemProperty ${'$'}paths -ErrorAction SilentlyContinue |
              Where-Object { ${'$'}_.DisplayName -match 'Antigravity|Cursor|Visual Studio Code|WorkBuddy' } |
              ForEach-Object {
                "{0}`t{1}`t{2}" -f (${'$'}_.DisplayName), (${'$'}_.InstallLocation), (${'$'}_.DisplayIcon)
              }
        """.trimIndent()

        val entries = try {
            val proc = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", ps)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            val finished = proc.waitFor(6, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                emptyList()
            } else {
                proc.inputStream.bufferedReader().readLines()
                    .filter { it.isNotBlank() }
                    .map { line ->
                        val parts = line.split('\t')
                        RegistryEntry(
                            displayName = parts.getOrElse(0) { "" }.trim(),
                            installLocation = parts.getOrElse(1) { "" }.trim(),
                            displayIcon = parts.getOrElse(2) { "" }.trim()
                        )
                    }
            }
        } catch (_: Exception) {
            emptyList()
        }

        registryCache = entries
        return entries
    }

    private fun stripIconPath(raw: String): String {
        return raw.trim()
            .removePrefix("\"")
            .replace(Regex(",\\s*-?\\d+$"), "")
            .removeSuffix("\"")
    }

    private fun findInWindowsRegistry(meta: BuiltinIdeMeta): String? {
        for (entry in loadWindowsRegistry()) {
            if (!meta.registryPattern.containsMatchIn(entry.displayName)) continue

            if (entry.displayIcon.isNotBlank()) {
                val iconPath = stripIconPath(entry.displayIcon)
                if (iconPath.lowercase().endsWith(".exe") && File(iconPath).isFile) {
                    return iconPath
                }
            }

            if (entry.installLocation.isNotBlank()) {
                val baseDir = File(entry.installLocation)
                if (baseDir.isDirectory) {
                    for (exe in meta.exeNames) {
                        val direct = File(baseDir, exe)
                        if (direct.isFile) return direct.absolutePath
                        val inBin = File(File(baseDir, "bin"), exe)
                        if (inBin.isFile) return inBin.absolutePath
                    }
                }
            }
        }
        return null
    }
}
