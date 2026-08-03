package com.ecds.deploy.frontend

data class FrontendBuildResult(
    val success: Boolean,
    val exitCode: Int,
    val output: String,
    val distPath: String? = null,
    val errorMessage: String? = null
)
