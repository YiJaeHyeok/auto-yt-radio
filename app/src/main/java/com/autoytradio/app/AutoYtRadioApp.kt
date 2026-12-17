package com.autoytradio.app

import android.app.Application

class AutoYtRadioApp : Application() {

    lateinit var radioController: RadioController
        private set

    override fun onCreate() {
        super.onCreate()
        radioController = RadioController(applicationContext)
    }

    companion object {
        fun controller(context: android.content.Context): RadioController {
            return (context.applicationContext as AutoYtRadioApp).radioController
        }
    }
}
