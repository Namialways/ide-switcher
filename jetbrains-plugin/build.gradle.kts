import java.util.Properties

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
