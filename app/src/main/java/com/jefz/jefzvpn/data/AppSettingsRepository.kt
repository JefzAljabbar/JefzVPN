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

    /** Mux xray (multiplex banyak koneksi dalam 1 tunnel). Default mati. Berlaku saat connect berikutnya. */
    private val _muxEnabled = MutableStateFlow(prefs.getBoolean("mux", false))
    val muxEnabled: StateFlow<Boolean> = _muxEnabled

    fun setMux(enabled: Boolean) {
        _muxEnabled.value = enabled
        prefs.edit().putBoolean("mux", enabled).apply()
    }

    /** YouTube/Google Video lewat jaringan langsung (tanpa tunnel). Default mati. */
    private val _youtubeDirect = MutableStateFlow(prefs.getBoolean("yt_direct", false))
    val youtubeDirect: StateFlow<Boolean> = _youtubeDirect

    fun setYoutubeDirect(enabled: Boolean) {
        _youtubeDirect.value = enabled
        prefs.edit().putBoolean("yt_direct", enabled).apply()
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
