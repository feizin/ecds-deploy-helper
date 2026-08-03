package com.ecds.deploy.config

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.credentialStore.CredentialAttributes
import com.intellij.ide.passwordSafe.PasswordSafe
import com.intellij.openapi.project.Project

@Service(Service.Level.PROJECT)
@State(name = "DeploySettings", storages = [Storage("ecds-deploy.xml")])
class DeploySettings : PersistentStateComponent<DeploySettingsState> {

    private var state = DeploySettingsState()

    override fun getState(): DeploySettingsState {
        return state
    }

    override fun loadState(state: DeploySettingsState) {
        this.state = state
    }

    private fun credentialAttributes(serverId: String): CredentialAttributes {
        return CredentialAttributes("ECDS Deploy Helper - Server $serverId")
    }

    fun getPassword(serverId: String): String {
        return PasswordSafe.instance.getPassword(credentialAttributes(serverId)) ?: ""
    }

    private fun storePassword(serverId: String, password: String) {
        PasswordSafe.instance.setPassword(credentialAttributes(serverId), password)
    }

    // Server management
    fun getServers(): List<ServerConfig> = state.servers.toList()

    fun addServer(server: ServerConfig, password: String = "") {
        state.servers.add(server)
        if (password.isNotEmpty()) {
            storePassword(server.id, password)
        }
    }

    fun updateServer(server: ServerConfig, password: String? = null) {
        val index = state.servers.indexOfFirst { it.id == server.id }
        if (index >= 0) {
            state.servers[index] = server
            if (password != null) {
                storePassword(server.id, password)
            }
        }
    }

    fun removeServer(id: String) {
        PasswordSafe.instance.setPassword(credentialAttributes(id), null)
        state.servers.removeIf { it.id == id }
    }

    fun getServerById(id: String): ServerConfig? {
        return state.servers.find { it.id == id }
    }

    fun getServersByEnvironment(environment: String): List<ServerConfig> {
        return state.servers.filter { it.environment == environment }
    }

    // Service management
    fun getServices(): List<ServiceConfig> = state.services.toList().sortedBy { it.name }

    fun addService(service: ServiceConfig) {
        state.services.add(service)
    }

    fun updateService(service: ServiceConfig) {
        val index = state.services.indexOfFirst { it.id == service.id }
        if (index >= 0) {
            state.services[index] = service
        }
    }

    fun removeService(id: String) {
        state.services.removeIf { it.id == id }
    }

    fun getServiceById(id: String): ServiceConfig? {
        return state.services.find { it.id == id }
    }

    fun getServicesByServer(serverId: String): List<ServiceConfig> {
        return state.services.filter { it.serverId == serverId }.sortedBy { it.name }
    }

    // Maven config
    fun getMavenConfig(): MavenConfig = state.mavenConfig

    fun setMavenConfig(config: MavenConfig) {
        state.mavenConfig = config
    }

    // Node config
    fun getNodeConfig(): NodeConfig = state.nodeConfig

    fun setNodeConfig(config: NodeConfig) {
        state.nodeConfig = config
    }

    companion object {
        @JvmStatic
        fun getInstance(project: Project): DeploySettings {
            return project.getService(DeploySettings::class.java)
        }
    }
}
