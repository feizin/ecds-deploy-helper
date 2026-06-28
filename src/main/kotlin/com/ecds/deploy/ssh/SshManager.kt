package com.ecds.deploy.ssh

import com.ecds.deploy.config.ServerConfig
import java.util.concurrent.ConcurrentHashMap

object SshManager {

    private val clients = ConcurrentHashMap<String, SshClient>()

    fun getClient(config: ServerConfig): SshClient {
        return clients.getOrPut(config.id) {
            SshClient(config)
        }
    }

    fun connect(config: ServerConfig): Boolean {
        val client = getClient(config)
        return if (client.isConnected) {
            true
        } else {
            client.connect()
        }
    }

    fun lastError(config: ServerConfig): String? {
        return clients[config.id]?.lastError
    }

    fun disconnect(serverId: String) {
        clients.remove(serverId)?.disconnect()
    }

    fun disconnectAll() {
        clients.values.forEach { it.disconnect() }
        clients.clear()
    }
}