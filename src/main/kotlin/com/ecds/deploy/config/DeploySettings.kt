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
        state.servers.forEach { loadPassword(it) }
    }

    private fun credentialAttributes(serverId: String): CredentialAttributes {
        return CredentialAttributes("ECDS Deploy Helper - Server $serverId")
    }

    private fun storePassword(server: ServerConfig) {
        PasswordSafe.instance.setPassword(credentialAttributes(server.id), server.password)
    }

    private fun loadPassword(server: ServerConfig) {
        PasswordSafe.instance.getPassword(credentialAttributes(server.id))?.let {
            server.password = it
        }
    }

    // Server management
    fun getServers(): List<ServerConfig> = state.servers.toList()

    fun addServer(server: ServerConfig) {
        state.servers.add(server)
        storePassword(server)
    }

    fun updateServer(server: ServerConfig) {
        val index = state.servers.indexOfFirst { it.id == server.id }
        if (index >= 0) {
            state.servers[index] = server
            storePassword(server)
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
    fun getServices(): List<ServiceConfig> = state.services.toList()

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
        return state.services.filter { it.serverId == serverId }
    }

    // Maven config
    fun getMavenConfig(): MavenConfig = state.mavenConfig

    fun setMavenConfig(config: MavenConfig) {
        state.mavenConfig = config
    }

    companion object {
        @JvmStatic
        fun getInstance(project: Project): DeploySettings {
            return project.getService(DeploySettings::class.java)
        }
    }
}
