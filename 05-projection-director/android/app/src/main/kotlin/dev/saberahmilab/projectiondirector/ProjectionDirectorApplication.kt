package dev.saberahmilab.projectiondirector

import android.app.Application
import dev.saberahmilab.core.glass.SaberaSdk

class ProjectionDirectorApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // SDK の初期化は Application で一度だけ（公式サンプルと同じ手順）。実機を使わない場合も無害。
        SaberaSdk.initialize(this, "ProjectionDirector")
    }
}
