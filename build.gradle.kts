import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform")
    id("org.jetbrains.changelog")
}

dependencies {
    implementation("com.hierynomus:sshj:0.38.0")

    testImplementation("junit:junit:4.13.2")

    intellijPlatform {
        intellijIdea("2025.1")
        testFramework(TestFrameworkType.Platform)
        bundledPlugin("com.intellij.java")
        bundledPlugin("org.jetbrains.idea.maven")
    }
}

changelog {
    version = providers.gradleProperty("version")
    path = file("CHANGELOG.md").canonicalPath
    header = provider { "[${version.get()}]" }
    itemPrefix = "-"
    keepUnreleasedSection = true
    unreleasedTerm = "[Unreleased]"
    groups = listOf("Added", "Changed", "Deprecated", "Removed", "Fixed", "Security")
}

intellijPlatform {
    signing {
        certificateChain = providers.gradleProperty("signCertificateChain")
        privateKey = providers.gradleProperty("signPrivateKey")
        password = providers.gradleProperty("signPrivateKeyPassword")
    }

    publishing {
        token = providers.gradleProperty("publishToken")
        channels = listOf("Stable")
    }

    pluginConfiguration {
        changeNotes = provider {
            changelog.renderItem(
                changelog.getLatest(),
                org.jetbrains.changelog.Changelog.OutputType.HTML
            )
        }
    }

    pluginVerification {
        ides {
            local("/Users/feizin/Applications/IntelliJ IDEA.app")
        }
    }
}