import java.util.Properties

plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.1.0"
    id("org.jetbrains.intellij.platform") version "2.5.0"
}

group = "com.ideswitcher"
version = "1.0.11"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

fun localProperty(name: String): String? {
    val fromGradle = providers.gradleProperty(name).orNull
    if (!fromGradle.isNullOrBlank()) {
        return fromGradle
    }
    val localFile = file("gradle.properties.local")
    if (!localFile.exists()) {
        return null
    }
    val props = Properties()
    localFile.reader(Charsets.UTF_8).use { props.load(it) }
    return props.getProperty(name)?.takeIf { it.isNotEmpty() }
}

dependencies {
    intellijPlatform {
        val localIdePath = localProperty("localIdePath")
        if (!localIdePath.isNullOrBlank() && file(localIdePath).exists()) {
            local(localIdePath)
        } else {
            intellijIdeaCommunity("2024.3")
        }
    }
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("junit:junit:4.13.2")
}

kotlin {
    jvmToolchain(21)
}

intellijPlatform {
    pluginConfiguration {
        id = "com.ideswitcher.plugin"
        name = "IDE Switcher"
        version = project.version.toString()
        description = """
            <p>Switch seamlessly between <b>JetBrains IDEs</b> (IntelliJ IDEA, PyCharm, WebStorm, GoLand, Android Studio, etc.) and <b>Antigravity IDE / Cursor / VS Code / WorkBuddy</b> with exact file, line, and column preservation.</p>
            <h3>Features</h3>
            <ul>
                <li><b>Exact Cursor Sync:</b> Automatically converts 0-based / 1-based line and column coordinates.</li>
                <li><b>One-Click Toolbar Button:</b> Quick Switch icon in the main toolbar (toggleable in Settings).</li>
                <li><b>Per-Project Memory:</b> Remembers your last-used target IDE per project root.</li>
                <li><b>Project Context &amp; Graceful Degradation:</b> Opens both the project root and target file together, and gracefully falls back to the project root for read-only / decompiled / Diff views.</li>
                <li><b>Auto-Save Before Switch:</b> Saves modified files before switching to keep line numbers in sync.</li>
                <li><b>Smart Auto-Detection:</b> Automatically detects installed Antigravity IDE, Cursor, VS Code, and WorkBuddy executables, with manual override and one-click re-detection in Settings.</li>
                <li><b>Windows Window Activation:</b> Brings existing target IDE windows to the foreground on Windows instead of only flashing in the taskbar.</li>
                <li><b>Custom External IDEs:</b> Extend support to Windsurf, Trae, or any CLI-compatible editor.</li>
            </ul>
            <h3>Shortcuts</h3>
            <ul>
                <li><code>Ctrl+Alt+1</code> (macOS: <code>Cmd+Alt+1</code>) — Quick Switch to default / per-project last-used IDE</li>
                <li><code>Ctrl+Alt+2</code> (macOS: <code>Cmd+Alt+2</code>) — Choose target IDE</li>
            </ul>
            <p><i>Works standalone for one-way jumping on regular source files. Install the companion extension in Antigravity IDE / Cursor / VS Code / WorkBuddy for two-way switching and exact Jupyter Notebook (.ipynb) cell syncing.</i></p>
            <hr/>
            <p>在 <b>JetBrains IDE</b>（IntelliJ IDEA、PyCharm、WebStorm、GoLand、Android Studio 等）与 <b>Antigravity IDE / Cursor / VS Code / WorkBuddy</b> 之间一键跳转当前文件，并精准定位到行号与列号。</p>
            <ul>
                <li><b>精准定位：</b>自动处理坐标基准差异，跳转后光标直达原行列。</li>
                <li><b>一键工具栏与按项目记忆：</b>主工具栏右上角提供一键跳转图标（可配置隐藏），支持按项目记住上次使用的目标 IDE。</li>
                <li><b>保留上下文与友好降级：</b>同时打开项目根目录与当前文件；非本地/反编译/Diff 视图自动降级为打开项目根目录。</li>
                <li><b>自动探测与前置激活：</b>内置探测 Antigravity / Cursor / VS Code / WorkBuddy，Windows 下自动尝试前置目标窗口。</li>
            </ul>
        """.trimIndent()
        changeNotes = """
            <h3>1.0.13</h3>
            <ul>
                <li>Added built-in <b>WorkBuddy</b> support and macOS common application path detection.</li>
                <li>Added one-click Quick Switch icon button in the main toolbar (configurable in Settings).</li>
                <li>Added per-project <code>lastUsed</code> target IDE memory with global fallback.</li>
                <li>Added Windows foreground window activation helper to reduce taskbar flashing.</li>
                <li>Added clear status bar tips when degrading non-local (read-only/decompiled/Diff) views to project root.</li>
                <li>Improved cold-start <code>.ipynb</code> cursor sync reliability: extended handoff TTL to 45s, added <code>fileOpened</code> listener with retry, and verified document readiness before consuming handoff.</li>
            </ul>
            <p><b>最新更新内容：</b></p>
            <ul>
                <li>新增内置 <b>WorkBuddy</b> 路径自动探测与配置支持。</li>
                <li>主工具栏右上角新增一键跳转图标按钮（可在设置页开关）。</li>
                <li>支持按项目根目录独立记住上次使用的目标 IDE。</li>
                <li>新增 Windows 窗口前置激活辅助与非本地视图友好降级提示。</li>
                <li>修复冷启动目标 IDE 打开 <code>.ipynb</code> 时定位失效的问题（握手有效期延长至 45 秒并补全 <code>fileOpened</code> 就绪校验与复核）。</li>
            </ul>
            <h3>1.0.11</h3>
            <ul>
                <li>Fixed binary compatibility on JetBrains 2024.2 (build 242) when opening the file chooser in Settings.</li>
            </ul>
            <h3>1.0.10</h3>
            <ul>
                <li>Unified plugin display name to <b>IDE Switcher</b> across JetBrains and VS Code ecosystems.</li>
                <li>Improved cross-platform path detection hint in <b>Settings → Tools → IDE Switcher</b>.</li>
                <li>Added custom external IDE support, one-click path re-detection, and line/column handoff sync.</li>
            </ul>
        """.trimIndent()
        ideaVersion {
            sinceBuild = "242"
            untilBuild = provider { null }
        }
    }
    buildSearchableOptions = false
}

tasks {
    test {
        useJUnitPlatform()
    }
}
