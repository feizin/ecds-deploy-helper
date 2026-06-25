package com.ecds.deploy.config

import com.intellij.util.xmlb.annotations.Attribute
import com.intellij.util.xmlb.annotations.Tag
import com.intellij.util.xmlb.annotations.Transient
import java.util.UUID

@Tag("server")
data class ServerConfig(
    @Attribute
    var id: String = UUID.randomUUID().toString(),
    @Attribute
    var name: String = "",
    @Attribute
    var host: String = "",
    @Attribute
    var port: Int = 22,
    @Attribute
    var username: String = "",
    @Transient
    var password: String = "",
    @Attribute
    var environment: String = ""  // e.g. "DEV", "SIT", "UAT"
)
