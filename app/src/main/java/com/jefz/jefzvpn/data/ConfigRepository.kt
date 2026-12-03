package com.jefz.jefzvpn.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.jefz.jefzvpn.core.ServerConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * Penyimpanan daftar [ServerConfig] di penyimpanan lokal aplikasi (bukan cloud,
 * karena ini data koneksi milik pengguna sendiri).
 */
class ConfigRepository(context: Context) {

    private val file = File(context.filesDir, "servers.json")
    private val gson = Gson()

    private val _servers = MutableStateFlow<List<ServerConfig>>(load())
    val servers: StateFlow<List<ServerConfig>> = _servers

    private val _activeServerId = MutableStateFlow<String?>(null)
    val activeServerId: StateFlow<String?> = _activeServerId

    private fun load(): List<ServerConfig> {
        if (!file.exists()) return emptyList()
        return try {
            val type = object : TypeToken<List<ServerConfig>>() {}.type
            gson.fromJson(file.readText(), type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun persist() {
        file.writeText(gson.toJson(_servers.value))
    }

    fun add(config: ServerConfig) {
        _servers.update { it + config }
        persist()
    }

    fun remove(id: String) {
        _servers.update { list -> list.filterNot { it.id == id } }
        persist()
    }

    fun update(config: ServerConfig) {
        _servers.update { list -> list.map { if (it.id == config.id) config else it } }
        persist()
    }

    fun setActive(id: String?) {
        _activeServerId.value = id
    }
}
