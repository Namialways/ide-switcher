plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.1.0"
    id("org.jetbrains.intellij.platform") version "2.5.0"
}

group = "com.ideswitcher"
version = "1.0.10"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        val localIdePath = providers.gradleProperty("localIdePath").orNull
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
        name = "IDE Switcher (Antigravity / Cursor / VS Code)"
        version = project.version.toString()
        description = "在 JetBrains（IDEA / PyCharm 等）与 Antigravity IDE、Cursor、VS Code 之间一键打开当前文件并精准定位行号列号。"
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
