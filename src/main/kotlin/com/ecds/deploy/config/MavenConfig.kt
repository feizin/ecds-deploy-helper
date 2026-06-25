package com.ecds.deploy.config

import com.intellij.util.xmlb.annotations.Attribute
import com.intellij.util.xmlb.annotations.Tag

@Tag("maven")
data class MavenConfig(
    @Attribute
    var mavenHome: String? = null,
    @Attribute
    var defaultCommand: String = "clean package -DskipTests",
    @Attribute
    var buildDirectory: String = "target"
)
