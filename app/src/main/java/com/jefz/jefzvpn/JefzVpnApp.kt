package com.jefz.jefzvpn

import android.app.Application
import com.jefz.jefzvpn.core.DebugLog
import com.jefz.jefzvpn.data.AppSettingsRepository
import com.jefz.jefzvpn.data.ConfigRepository
import com.jefz.jefzvpn.data.UsageStore

class JefzVpnApp : Application() {
    lateinit var repository: ConfigRepository
        private set
    lateinit var appSettings: AppSettingsRepository
        private set
    lateinit var usage: UsageStore
        private set

    override fun onCreate() {
        super.onCreate()
        DebugLog.init(this) // paling awal, supaya crash apapun sesudah ini ikut tercatat
        repository = ConfigRepository(this)
        appSettings = AppSettingsRepository(this)
        usage = UsageStore(this)
    }
}
