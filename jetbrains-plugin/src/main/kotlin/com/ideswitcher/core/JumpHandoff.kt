package com.ideswitcher.core

import java.io.File
import kotlin.math.abs

data class JumpHandoffPayload(
    val filePath: String,
    val line: Int,
    val column: Int,
    val totalLines: Int,
    val lineText: String,
    val prevLine: String,
    val nextLine: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class DocumentMatchResult(
    val line: Int,
    val column: Int
)

object JumpHandoff {

    const val HANDOFF_FILE_NAME = "ide-switcher-handoff.json"
    /** 45 秒有效期：覆盖冷启动目标 IDE 并加载 Notebook/项目的耗时（精确匹配路径且消费即删） */
    const val HANDOFF_TTL_MS = 45_000L

    fun getHandoffFile(): File = File(System.getProperty("java.io.tmpdir"), HANDOFF_FILE_NAME)

    fun normalizePathForCompare(path: String): String {
        val normalized = try {
            File(path).canonicalPath.replace('\\', '/')
        } catch (_: Exception) {
            path.replace('\\', '/')
        }
        return if (IdeDetector.isWindows()) normalized.lowercase() else normalized
    }

    fun escapeJson(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format("\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    fun toJson(payload: JumpHandoffPayload): String {
        return buildString {
            append('{')
            append("\"filePath\":\"").append(escapeJson(payload.filePath)).append("\",")
            append("\"line\":").append(payload.line).append(',')
            append("\"column\":").append(payload.column).append(',')
            append("\"totalLines\":").append(payload.totalLines).append(',')
            append("\"lineText\":\"").append(escapeJson(payload.lineText)).append("\",")
            append("\"prevLine\":\"").append(escapeJson(payload.prevLine)).append("\",")
            append("\"nextLine\":\"").append(escapeJson(payload.nextLine)).append("\",")
            append("\"timestamp\":").append(payload.timestamp)
            append('}')
        }
    }

    fun parseJson(raw: String): JumpHandoffPayload? {
        val filePath = extractJsonString(raw, "filePath") ?: return null
        val timestamp = extractJsonLong(raw, "timestamp") ?: return null
        return JumpHandoffPayload(
            filePath = filePath,
            line = extractJsonLong(raw, "line")?.toInt() ?: 0,
            column = extractJsonLong(raw, "column")?.toInt() ?: 0,
            totalLines = (extractJsonLong(raw, "totalLines")?.toInt() ?: 1).coerceAtLeast(1),
            lineText = extractJsonString(raw, "lineText") ?: "",
            prevLine = extractJsonString(raw, "prevLine") ?: "",
            nextLine = extractJsonString(raw, "nextLine") ?: "",
            timestamp = timestamp
        )
    }

    fun write(payload: JumpHandoffPayload, targetFile: File = getHandoffFile()) {
        try {
            targetFile.writeText(toJson(payload), Charsets.UTF_8)
        } catch (_: Exception) {
            // 握手文件写入失败不影响主 CLI 跳转流程
        }
    }

    /**
     * 读取并按条件消费握手文件：仅当存在、未过期且路径匹配时返回并立即删除。
     */
    fun consumeMatching(
        targetFilePath: String,
        now: Long = System.currentTimeMillis(),
        targetFile: File = getHandoffFile()
    ): JumpHandoffPayload? {
        if (!targetFile.isFile) return null
        return try {
            val raw = targetFile.readText(Charsets.UTF_8)
            val data = parseJson(raw)
            if (data == null) {
                safeDelete(targetFile)
                return null
            }

            if (now - data.timestamp > HANDOFF_TTL_MS || now - data.timestamp < -HANDOFF_TTL_MS) {
                safeDelete(targetFile)
                return null
            }

            if (normalizePathForCompare(data.filePath) != normalizePathForCompare(targetFilePath)) {
                return null
            }

            safeDelete(targetFile)
            data
        } catch (_: Exception) {
            safeDelete(targetFile)
            null
        }
    }

    /**
     * 通用文档行匹配算法：在目标编辑器（含 PyCharm Jupyter Notebook 虚拟文档与普通文本）中
     * 综合当前行文本、上下行上下文与相对位置消歧，返回精准的 0-based (line, column)。
     */
    fun matchDocumentLine(lines: List<String>, handoff: JumpHandoffPayload): DocumentMatchResult? {
        if (lines.isEmpty()) return null

        val totalDocLines = lines.size.coerceAtLeast(1)
        val targetRatio = (handoff.line.toDouble() / handoff.totalLines.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        val targetExact = handoff.lineText
        val targetTrim = handoff.lineText.trim()
        val prevTrim = handoff.prevLine.trim()
        val nextTrim = handoff.nextLine.trim()

        var bestScore = -1.0
        var bestResult: DocumentMatchResult? = null

        for (i in lines.indices) {
            val current = lines[i]
            val currentTrim = current.trim()
            // 跳过 PyCharm Notebook 单元格不可编辑标记行（#%%）
            if (currentTrim.startsWith("#%%")) continue
            val prevLine = if (i > 0) lines[i - 1].trim() else ""
            val nextLine = if (i + 1 < lines.size) lines[i + 1].trim() else ""

            var score = 0.0
            if (targetTrim.isNotEmpty()) {
                score += when {
                    current == targetExact -> 200.0
                    currentTrim == targetTrim -> 160.0
                    else -> continue
                }
            } else {
                if (currentTrim.isNotEmpty()) continue
                if (prevTrim.isEmpty() && nextTrim.isEmpty()) continue
                score += 40.0
            }

            if (prevTrim.isNotEmpty() && prevLine == prevTrim) {
                score += 100.0
            }
            if (nextTrim.isNotEmpty() && nextLine == nextTrim) {
                score += 100.0
            }

            val candidateRatio = i.toDouble() / totalDocLines
            val ratioBonus = (30.0 - abs(candidateRatio - targetRatio) * 30.0).coerceAtLeast(0.0)
            score += ratioBonus

            if (score > bestScore) {
                bestScore = score
                bestResult = DocumentMatchResult(
                    line = i,
                    column = handoff.column.coerceIn(0, current.length)
                )
            }
        }

        if (bestResult == null) {
            val fallbackLine = (targetRatio * (totalDocLines - 1)).toInt().coerceIn(0, totalDocLines - 1)
            return DocumentMatchResult(line = fallbackLine, column = 0)
        }
        return bestResult
    }

    private fun safeDelete(file: File) {
        try {
            file.delete()
        } catch (_: Exception) {
            // ignore
        }
    }

    private fun extractJsonLong(json: String, key: String): Long? {
        val pattern = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(-?\\d+)")
        return pattern.find(json)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    private fun extractJsonString(json: String, key: String): String? {
        val marker = "\"$key\""
        var idx = json.indexOf(marker)
        if (idx < 0) return null
        idx = json.indexOf(':', idx + marker.length)
        if (idx < 0) return null
        idx++
        while (idx < json.length && json[idx].isWhitespace()) idx++
        if (idx >= json.length || json[idx] != '"') return null
        idx++

        val sb = StringBuilder()
        while (idx < json.length) {
            val ch = json[idx++]
            if (ch == '"') {
                return sb.toString()
            }
            if (ch == '\\' && idx < json.length) {
                when (val esc = json[idx++]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (idx + 4 <= json.length) {
                            val hex = json.substring(idx, idx + 4)
                            hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                            idx += 4
                        }
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
        }
        return null
    }
}
