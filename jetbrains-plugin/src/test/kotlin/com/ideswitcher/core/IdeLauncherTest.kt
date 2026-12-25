package com.ideswitcher.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class IdeLauncherTest {

    @Test
    fun `toOneBased converts 0-based coordinates safely`() {
        assertEquals(1, IdeLauncher.toOneBased(0))
        assertEquals(10, IdeLauncher.toOneBased(9))
        assertEquals(1, IdeLauncher.toOneBased(-2))
        assertEquals(1, IdeLauncher.toOneBased(null))
    }

    @Test
    fun `buildLaunchSpec builds VS Code --goto args with project root and Chinese path`() {
        val spec = IdeLauncher.buildLaunchSpec(
            kind = IdeKind.VSCODE,
            executable = "E:\\software\\Antigravity IDE\\Antigravity IDE.exe",
            context = JumpContext(
                projectRoot = "D:\\我的项目\\demo app",
                filePath = "D:\\我的项目\\demo app\\src\\App.kt",
                zeroBasedLine = 24,
                zeroBasedColumn = 5,
                openProjectWithFile = true
            )
        )

        assertEquals("E:\\software\\Antigravity IDE\\Antigravity IDE.exe", spec.command)
        assertEquals(
            listOf(
                "D:\\我的项目\\demo app",
                "--goto",
                "D:\\我的项目\\demo app\\src\\App.kt:25:6"
            ),
            spec.args
        )
    }

    @Test
    fun `buildLaunchSpec degrades to project root when filePath is null`() {
        val spec = IdeLauncher.buildLaunchSpec(
            kind = IdeKind.VSCODE,
            executable = "D:\\software\\cursor\\cursor\\Cursor.exe",
            context = JumpContext(
                projectRoot = "D:\\work\\demo",
                filePath = null,
                zeroBasedLine = null,
                zeroBasedColumn = null,
                openProjectWithFile = true
            )
        )

        assertEquals(listOf("D:\\work\\demo"), spec.args)
    }

    @Test
    fun `preferNativeExe resolves extensionless POSIX script to native Cursor exe on Windows`() {
        if (!IdeDetector.isWindows()) return
        val tmpDir = Files.createTempDirectory("ide-switcher-exe-").toFile()
        try {
            val binDir = File(tmpDir, "resources/app/bin")
            binDir.mkdirs()
            val posixScript = File(binDir, "cursor").apply { writeText("#!/usr/bin/env sh\n") }
            val nativeExe = File(tmpDir, "Cursor.exe").apply { writeText("") }

            val resolved = IdeDetector.preferNativeExe(posixScript.absolutePath, listOf("Cursor.exe"))
            assertEquals(nativeExe.absolutePath, resolved)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun `LaunchCooldown throttles duplicate triggers within window but allows different file or target`() {
        val cooldown = LaunchCooldown(1500L)
        assertFalse(cooldown.shouldThrottle("cursor", "D:\\a.kt", 1000L))
        assertTrue(cooldown.shouldThrottle("cursor", "D:\\a.kt", 2000L))
        assertFalse(cooldown.shouldThrottle("cursor", "D:\\b.kt", 2000L))
        assertFalse(cooldown.shouldThrottle("antigravity", "D:\\a.kt", 2000L))
        assertFalse(cooldown.shouldThrottle("cursor", "D:\\a.kt", 2600L))
    }

    @Test
    fun `JumpHandoff toJson safely escapes Windows paths, quotes, and Chinese characters`() {
        val json = JumpHandoff.toJson(
            JumpHandoffPayload(
                filePath = "D:\\study\\第3章\\2.1_Runtime.ipynb",
                line = 15,
                column = 4,
                totalLines = 90,
                lineText = "print(\"你好\")",
                prevLine = "# 前一行",
                nextLine = "return True",
                timestamp = 1700000000000L
            )
        )
        assertEquals(
            "{\"filePath\":\"D:\\\\study\\\\第3章\\\\2.1_Runtime.ipynb\",\"line\":15,\"column\":4,\"totalLines\":90,\"lineText\":\"print(\\\"你好\\\")\",\"prevLine\":\"# 前一行\",\"nextLine\":\"return True\",\"timestamp\":1700000000000}",
            json
        )
    }

    @Test
    fun `JumpHandoff consumeMatching parses json, normalizes path, deletes once consumed, and respects TTL`() {
        val tmpFile = Files.createTempFile("ide-switcher-handoff-", ".json").toFile()
        try {
            val now = 1700000000000L
            val crossPlatformPath = File(tmpFile.parentFile, "ide-switcher-study/第3章-LangChain高级/2.2_Middleware.ipynb").absolutePath
            val dotSegmentPath = File(tmpFile.parentFile, "ide-switcher-study/./第3章-LangChain高级/2.2_Middleware.ipynb").absolutePath

            JumpHandoff.write(
                JumpHandoffPayload(
                    filePath = crossPlatformPath,
                    line = 12,
                    column = 6,
                    totalLines = 80,
                    lineText = "agent = create_agent(\"gpt-4o\")",
                    prevLine = "# build agent",
                    nextLine = "return agent",
                    timestamp = now
                ),
                tmpFile
            )

            val consumed = JumpHandoff.consumeMatching(
                targetFilePath = dotSegmentPath,
                now = now + 1000L,
                targetFile = tmpFile
            )
            assertEquals("agent = create_agent(\"gpt-4o\")", consumed?.lineText)
            assertEquals(6, consumed?.column)
            assertFalse(tmpFile.exists())

            if (IdeDetector.isWindows()) {
                JumpHandoff.write(
                    JumpHandoffPayload(
                        filePath = "D:\\study\\python\\第3章-LangChain高级\\2.2_Middleware.ipynb",
                        line = 12,
                        column = 6,
                        totalLines = 80,
                        lineText = "agent = create_agent(\"gpt-4o\")",
                        prevLine = "# build agent",
                        nextLine = "return agent",
                        timestamp = now
                    ),
                    tmpFile
                )
                val winConsumed = JumpHandoff.consumeMatching(
                    targetFilePath = "d:/study/python/第3章-LangChain高级/2.2_Middleware.ipynb",
                    now = now + 1000L,
                    targetFile = tmpFile
                )
                assertEquals("agent = create_agent(\"gpt-4o\")", winConsumed?.lineText)
                assertFalse(tmpFile.exists())
            }

            JumpHandoff.write(
                JumpHandoffPayload(
                    filePath = crossPlatformPath,
                    line = 1,
                    column = 0,
                    totalLines = 10,
                    lineText = "x = 1",
                    prevLine = "",
                    nextLine = "",
                    timestamp = now
                ),
                tmpFile
            )
            val coldStartHit = JumpHandoff.consumeMatching(
                targetFilePath = crossPlatformPath,
                now = now + 15_000L,
                targetFile = tmpFile
            )
            assertEquals(1, coldStartHit?.line)

            JumpHandoff.write(
                JumpHandoffPayload(
                    filePath = crossPlatformPath,
                    line = 1,
                    column = 0,
                    totalLines = 10,
                    lineText = "x = 1",
                    prevLine = "",
                    nextLine = "",
                    timestamp = now
                ),
                tmpFile
            )
            val expired = JumpHandoff.consumeMatching(
                targetFilePath = crossPlatformPath,
                now = now + 50_000L,
                targetFile = tmpFile
            )
            assertEquals(null, expired)
            assertFalse(tmpFile.exists())
        } finally {
            if (tmpFile.exists()) tmpFile.delete()
        }
    }

    @Test
    fun `JumpHandoff matchDocumentLine locates exact line using context and relative ratio`() {
        val lines = listOf(
            "#%%",
            "from dotenv import load_dotenv",
            "load_dotenv()",
            "#%%",
            "# 第一处",
            "res = run_middleware(ctx)",
            "print(res)",
            "#%%",
            "# 第二处",
            "res = run_middleware(ctx)",
            "return res"
        )
        val match = JumpHandoff.matchDocumentLine(
            lines,
            JumpHandoffPayload(
                filePath = "D:\\demo\\2.2_Middleware.ipynb",
                line = 9,
                column = 6,
                totalLines = 11,
                lineText = "res = run_middleware(ctx)",
                prevLine = "# 第二处",
                nextLine = "return res",
                timestamp = 1700000000000L
            )
        )
        assertEquals(DocumentMatchResult(line = 9, column = 6), match)
    }

    @Test
    fun `BuiltinIdeRegistry includes WorkBuddy`() {
        val ids = BuiltinIdeRegistry.targets.map { it.id }.toSet()
        assertEquals(setOf("antigravity", "cursor", "vscode", "workbuddy"), ids)
    }

    @Test
    fun `SwitcherSettingsState remembers lastUsedTarget per project with global fallback`() {
        val state = com.ideswitcher.settings.SwitcherSettingsState()
        state.recordLastUsedTarget("cursor", "D:\\work\\backend")
        state.recordLastUsedTarget("workbuddy", "D:\\work\\frontend")

        assertEquals("cursor", state.getLastUsedTargetForProject("D:\\work\\backend\\"))
        assertEquals("workbuddy", state.getLastUsedTargetForProject("D:\\work\\frontend"))
        // 未记录过的新项目回退到全局最近一次目标
        assertEquals("workbuddy", state.getLastUsedTargetForProject("D:\\work\\other"))
    }
}
