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

    /** Server khusus YouTube (opsional): domain YouTube/Google Video lewat server ini. */
    val youtubeServerId = MutableStateFlow(prefs.getString("yt_server", null))

    fun setYoutubeServer(id: String?) {
        youtubeServerId.value = id
        prefs.edit().apply { if (id == null) remove("yt_server") else putString("yt_server", id) }.apply()
    }

    /** Kunci layar kontrol (cegah server/tombol terubah tak sengaja). */
    val locked = MutableStateFlow(prefs.getBoolean("locked", false))

    fun toggleLock() {
        locked.value = !locked.value
        prefs.edit().putBoolean("locked", locked.value).apply()
    }

    /** Susunan teks ikon kecepatan di status bar: 0 = horizontal, 1 = vertikal. */
    val speedLayout = MutableStateFlow(prefs.getInt("speed_layout", 0))

    fun toggleSpeedLayout() {
        speedLayout.value = 1 - speedLayout.value
        prefs.edit().putInt("speed_layout", speedLayout.value).apply()
    }

    /** Mode debug: xray mencatat akses (nama domain) ke log. Berlaku saat connect berikutnya. */
    val debug = MutableStateFlow(prefs.getBoolean("debug", false))

    fun setDebug(on: Boolean) {
        debug.value = on
        prefs.edit().putBoolean("debug", on).apply()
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
