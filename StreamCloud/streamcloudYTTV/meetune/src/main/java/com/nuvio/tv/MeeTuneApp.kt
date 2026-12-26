package com.nuvio.tv

import android.app.Application
import com.liskovsoft.sharedutils.prefs.GlobalPreferences

class MeeTuneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // (the engine reads its settings through this one, wherever it is first asked from)
        GlobalPreferences.instance(this)
    }
}
