package com.grit.app.nativepreview

import android.app.Application
import com.grit.app.nativepreview.data.AstraStore
import com.grit.app.nativepreview.data.LocalPrefs
import com.grit.app.nativepreview.data.db.AstraDatabase

/**
 * Startup: begins the DataStore read and the Room open on a background thread while the
 * activity is still being created, so the first frame does not wait for disk. The singletons are
 * synchronized, so the activity simply picks up the warmed instances (or waits for them).
 */
class AstraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Thread({
            LocalPrefs.get(this)
            runCatching { AstraDatabase.get(this).openHelper.writableDatabase }
            AstraStore.get(this)
        }, "astra-warmup").apply { priority = Thread.NORM_PRIORITY - 1 }.start()
    }
}
