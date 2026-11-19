import org.jetbrains.changelog.Changelog
import org.jetbrains.changelog.markdownToHTML
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.changelog")
    id("org.jetbrains.intellij.platform")
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        // Rely on Java default methods of platform interfaces instead of generating forwarding stubs. Otherwise
        // every class implementing e.g. StatusBarWidget "overrides" its deprecated defaults, which the Plugin
        // Verifier reports as deprecated API usage.
        jvmDefault = JvmDefaultMode.NO_COMPATIBILITY
    }
}

// Read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin.html
dependencies {
    testImplementation(libs.junit)

    intellijPlatform {
        intellijIdea(providers.gradleProperty("platformVersion"))
        testFramework(TestFrameworkType.Platform)

        bundledPlugin("Git4Idea")
    }
}

intellijPlatform {
    pluginConfiguration {
        // Release notes shown in the IDE and on JetBrains Marketplace, taken from CHANGELOG.md:
        // the section matching the version being built, or [Unreleased] for development builds.
        changeNotes = providers.provider {
            with(changelog) {
                renderItem(
                    (getOrNull(project.version.toString()) ?: getUnreleased())
                        .withHeader(false)
                        .withEmptySections(false),
                    Changelog.OutputType.HTML,
                )
            }
        }

        // The plugin description shown in the IDE and on Marketplace, taken from README.md.
        description = providers.fileContents(layout.projectDirectory.file("README.md")).asText.map {
            val start = "<!-- Plugin description -->"
            val end = "<!-- Plugin description end -->"
            with(it.lines()) {
                if (!containsAll(listOf(start, end))) {
                    throw GradleException("Plugin description section not found in README.md:\n$start ... $end")
                }
                subList(indexOf(start) + 1, indexOf(end)).joinToString("\n").let(::markdownToHTML)
            }
        }

        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
        }
    }

    // Optional author signature. Marketplace signs every plugin itself, so this is only needed if you want
    // users to be able to verify the archive came from you. Values come from GitHub secrets on CI.
    signing {
        certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
        privateKey = providers.environmentVariable("PRIVATE_KEY")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }

    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
        // 1.2.0 -> "default" (stable) channel; 1.2.0-beta.1 -> "beta" channel.
        channels = providers.provider {
            listOf(project.version.toString().substringAfter('-', "").substringBefore('.').ifEmpty { "default" })
        }
    }

    // Binary-compatibility check against the IDE releases matching sinceBuild/untilBuild.
    pluginVerification {
        ides {
            recommended()
        }
        // Known false positives, each documented in the file. Anything else still fails the build.
        ignoredProblemsFile = layout.projectDirectory.file("plugin-verifier-ignored-problems.txt")
    }
}

changelog {
    groups.empty()
    repositoryUrl = providers.gradleProperty("pluginRepositoryUrl")
}
