package dev.saberahmilab.vjconductor

import android.app.Application

class VjApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        dev.saberahmilab.core.glass.SaberaSdk.initialize(this, "VjConductor")
    }
}
