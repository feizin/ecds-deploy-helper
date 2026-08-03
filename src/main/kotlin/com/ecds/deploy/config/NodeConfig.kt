package com.ecds.deploy.config

import com.intellij.util.xmlb.annotations.Attribute
import com.intellij.util.xmlb.annotations.Tag

@Tag("node")
data class NodeConfig(
    @Attribute
    var nodePath: String? = null,
    @Attribute
    var defaultBuildCommand: String = "npm run build",
    @Attribute
    var defaultPackageManager: PackageManager = PackageManager.AUTO
)
