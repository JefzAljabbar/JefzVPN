package com.jefz.jefzvpn.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * Menyimpan daftar package name aplikasi yang DIKECUALIKAN dari VPN (split tunneling).
 * Berguna untuk app perbankan/tertentu yang perlu tetap pakai jaringan asli.
 */
class AppSettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("jefzvpn_prefs", Context.MODE_PRIVATE)

    /** Early data (WS 0-RTT) pernah gagal untuk server ini -> jangan dipakai lagi. */
    fun isEarlyDataBroken(serverId: String): Boolean = prefs.getBoolean("ed_broken_$serverId", false)

    fun setEarlyDataBroken(serverId: String, broken: Boolean) {
        prefs.edit().putBoolean("ed_broken_$serverId", broken).apply()
    }

    /** 0 = Dark, 1 = Light, 2 = Glass. */
    val theme = MutableStateFlow(prefs.getInt("theme", 0))

    fun cycleTheme() {
        val n = (theme.value + 1) % 3
        theme.value = n
        prefs.edit().putInt("theme", n).apply()
    }

    private val file = File(context.filesDir, "excluded_apps.json")
    private val gson = Gson()

    private val _excludedPackages = MutableStateFlow(load())
    val excludedPackages: StateFlow<Set<String>> = _excludedPackages

    private fun load(): Set<String> {
        if (!file.exists()) return emptySet()
        return try {
            val type = object : TypeToken<Set<String>>() {}.type
            gson.fromJson(file.readText(), type) ?: emptySet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    private fun persist() {
        file.writeText(gson.toJson(_excludedPackages.value))
    }

    fun toggle(packageName: String) {
        _excludedPackages.update { current ->
            if (packageName in current) current - packageName else current + packageName
        }
        persist()
    }
}
