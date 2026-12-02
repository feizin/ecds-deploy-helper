import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import java.util.Properties

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform")
    id("org.jetbrains.changelog")
}

val localProperties = providers.fileContents(layout.projectDirectory.file("gradle-local.properties"))
    .asText
    .map { content ->
        Properties().apply { load(content.reader()) }
    }

fun localOrGradleProperty(name: String) =
    providers.gradleProperty(name)
        .orElse(localProperties.map { it.getProperty(name) })

val verifyIdeaPath = localOrGradleProperty("verifyIdeaPath")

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
        certificateChain = localOrGradleProperty("signCertificateChain")
            .orElse(providers.environmentVariable("CERTIFICATE_CHAIN"))
            .orElse(providers.provider { file("chain.crt").readText() })
        privateKey = localOrGradleProperty("signPrivateKey")
            .orElse(providers.environmentVariable("PRIVATE_KEY"))
            .orElse(providers.provider { file("private.pem").readText() })
        password = localOrGradleProperty("signPrivateKeyPassword")
            .orElse(providers.environmentVariable("PRIVATE_KEY_PASSWORD"))
    }

    publishing {
        token = localOrGradleProperty("publishToken")
            .orElse(providers.environmentVariable("PUBLISH_TOKEN"))
        channels = listOf("Stable")
    }

    pluginConfiguration {
        version = providers.gradleProperty("pluginVersion")
        ideaVersion {
            sinceBuild = providers.gradleProperty("platformVersionSinceBuild")
            untilBuild = providers.gradleProperty("platformVersionUntilBuild")
        }
        changeNotes = provider {
            changelog.renderItem(
                changelog.getLatest(),
                org.jetbrains.changelog.Changelog.OutputType.HTML
            )
        }
    }

    pluginVerification {
        ides {
            if (verifyIdeaPath.isPresent) {
                local(verifyIdeaPath)
            } else {
                recommended()
            }
        }
    }
}
