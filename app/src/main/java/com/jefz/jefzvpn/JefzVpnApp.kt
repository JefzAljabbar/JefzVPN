package com.jefz.jefzvpn

import android.app.Application
import com.jefz.jefzvpn.data.ConfigRepository

class JefzVpnApp : Application() {
    lateinit var repository: ConfigRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = ConfigRepository(this)
    }
}
