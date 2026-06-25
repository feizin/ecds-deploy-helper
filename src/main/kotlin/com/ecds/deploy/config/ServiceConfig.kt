package com.ecds.deploy.config

import com.intellij.util.xmlb.annotations.Attribute
import com.intellij.util.xmlb.annotations.Tag
import java.util.UUID

@Tag("service")
data class ServiceConfig(
    @Attribute
    var id: String = UUID.randomUUID().toString(),
    @Attribute
    var name: String = "",
    @Attribute
    var serverId: String = "",
    @Attribute
    var deployPath: String = "",
    @Attribute
    var startCommand: String = "",
    @Attribute
    var stopScript: String = "",
    @Attribute
    var jarPattern: String = "*.jar",
    @Attribute
    var pomPath: String = "pom.xml"
)
