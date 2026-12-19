package com.osraworm

import android.app.Application
import com.osraworm.di.AppContainer

/**
 * Application class holding the single AppContainer instance. Everything
 * that needs a dependency reaches it through `application as OsraWormApp`.
 */
class OsraWormApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
