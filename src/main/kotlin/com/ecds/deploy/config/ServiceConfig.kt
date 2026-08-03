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
    var pomPath: String = "pom.xml",

    // 前端服务字段
    @Attribute
    var type: ServiceType = ServiceType.BACKEND,
    @Attribute
    var projectPath: String = "",
    @Attribute
    var buildCommand: String = "npm run build",
    @Attribute
    var outputDir: String = "dist",
    @Attribute
    var packageManager: PackageManager = PackageManager.AUTO,
    @Attribute
    var nodePath: String? = null,
    @Attribute
    var backupCount: Int = 5,
    @Attribute
    var remoteBackupPath: String = "",
    @Attribute
    var preUploadCommand: String = "",
    @Attribute
    var postUploadCommand: String = ""
) {
    val isBackend: Boolean
        get() = type == ServiceType.BACKEND

    val isFrontend: Boolean
        get() = type == ServiceType.FRONTEND
}
