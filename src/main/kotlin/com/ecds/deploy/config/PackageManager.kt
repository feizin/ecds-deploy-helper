package com.ecds.deploy.config

enum class PackageManager(val command: String, val defaultBuildCommand: String) {
    AUTO("auto", "npm run build"),
    NPM("npm", "npm run build"),
    YARN("yarn", "yarn build"),
    PNPM("pnpm", "pnpm build")
}
