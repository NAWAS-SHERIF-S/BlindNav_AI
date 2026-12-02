package com.blindnavai.app

import android.app.Application
import com.blindnavai.app.utilities.AppContainer
import com.blindnavai.app.utilities.TempStorageCleaner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BlindNavApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            TempStorageCleaner.clearTemporaryCaches(this@BlindNavApplication)
        }
    }
}
