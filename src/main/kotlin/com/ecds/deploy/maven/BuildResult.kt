package com.ecds.deploy.maven

data class BuildResult(
    val success: Boolean,
    val exitCode: Int,
    val output: String,
    val jarPath: String? = null,
    val errorMessage: String? = null
)
