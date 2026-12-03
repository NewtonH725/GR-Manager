package com.grmanager

import android.app.Application
import com.grmanager.session.CameraSessionController
import com.grmanager.storage.CredentialsStore

class GrManagerApp : Application() {
    lateinit var sessionController: CameraSessionController
        private set

    override fun onCreate() {
        super.onCreate()
        val store = CredentialsStore(this)
        sessionController = CameraSessionController(this, store)
    }
}
