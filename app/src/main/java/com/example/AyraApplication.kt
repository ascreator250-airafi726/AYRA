package com.example

import android.app.Application

class AyraApplication : Application() {
    lateinit var controller: AyraAssistantController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = AyraAssistantController(this)
    }
}
