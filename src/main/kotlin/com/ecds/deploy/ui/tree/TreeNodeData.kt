package com.ecds.deploy.ui.tree

import com.ecds.deploy.config.ServerConfig
import com.ecds.deploy.config.ServiceConfig

sealed class TreeNodeData {
    data class ServerNode(val config: ServerConfig) : TreeNodeData()
    data class ServiceNode(val config: ServiceConfig) : TreeNodeData()
}