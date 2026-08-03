package com.ecds.deploy.config

import com.intellij.util.xmlb.annotations.OptionTag
import com.intellij.util.xmlb.annotations.XCollection

class DeploySettingsState {
    @XCollection(style = XCollection.Style.v2)
    var servers: MutableList<ServerConfig> = mutableListOf()

    @XCollection(style = XCollection.Style.v2)
    var services: MutableList<ServiceConfig> = mutableListOf()

    @OptionTag
    var mavenConfig: MavenConfig = MavenConfig()

    @OptionTag
    var nodeConfig: NodeConfig = NodeConfig()
}
