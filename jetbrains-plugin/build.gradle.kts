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
            <p>Switch seamlessly between <b>JetBrains IDEs</b> (IntelliJ IDEA, PyCharm, WebStorm, GoLand, etc.) and <b>Antigravity IDE / Cursor / VS Code</b> with exact file, line, and column preservation.</p>
            <h3>Features</h3>
            <ul>
                <li><b>Exact Cursor Sync:</b> Automatically converts 0-based / 1-based line and column coordinates.</li>
                <li><b>Project Context Preserved:</b> Opens both the project root and the target file together.</li>
                <li><b>Auto-Save Before Switch:</b> Saves modified files before switching to keep line numbers in sync.</li>
                <li><b>Smart Auto-Detection:</b> Automatically detects installed Antigravity, Cursor, and VS Code executables, with manual override and one-click re-detection in Settings.</li>
                <li><b>Custom External IDEs:</b> Extend support to Windsurf, Trae, or any CLI-compatible editor.</li>
            </ul>
            <h3>Shortcuts</h3>
            <ul>
                <li><code>Ctrl+Alt+1</code> (macOS: <code>Cmd+Alt+1</code>) — Quick Switch to default / last-used IDE</li>
                <li><code>Ctrl+Alt+2</code> (macOS: <code>Cmd+Alt+2</code>) — Choose target IDE</li>
            </ul>
            <p><i>Install the companion extension in Antigravity IDE / Cursor / VS Code for two-way switching.</i></p>
            <hr/>
            <p>在 <b>JetBrains IDE</b>（IntelliJ IDEA、PyCharm、WebStorm、GoLand 等）与 <b>Antigravity IDE / Cursor / VS Code</b> 之间一键跳转当前文件，并精准定位到行号与列号。</p>
            <ul>
                <li><b>精准定位：</b>自动处理坐标基准差异，跳转后光标直达原行列。</li>
                <li><b>保留上下文：</b>同时打开项目根目录与当前文件，避免只打开孤立单文件。</li>
                <li><b>自动探测与保存：</b>支持自动探测本机 IDE 路径、跳转前自动保存及自定义外部编辑器。</li>
            </ul>
        """.trimIndent()
        changeNotes = """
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
            <p><b>1.0.10 更新内容：</b></p>
            <ul>
                <li>统一插件名称为 <b>IDE Switcher</b>。</li>
                <li>优化设置页跨平台路径探测提示，支持一键重新探测与自定义外部 IDE。</li>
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
