package com.allformat.player

import android.app.Application
import com.allformat.player.di.AppContainer

class XPlayerApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
