package com.titan.tunnel

import android.app.Application
import com.titan.tunnel.data.ProfileRepository
import com.titan.tunnel.data.SettingsRepository

class TitanApp : Application() {
    lateinit var settingsRepo: SettingsRepository
        private set
    lateinit var profileRepo: ProfileRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settingsRepo = SettingsRepository(this)
        profileRepo = ProfileRepository(this)
    }

    companion object {
        lateinit var instance: TitanApp
            private set
    }
}
