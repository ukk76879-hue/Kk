package com.grit.app.nativepreview.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

/*
 * DataStore files. Each one migrates, once and automatically, the SharedPreferences file of the
 * same data so existing values (Phase 2 preview prefs; the installed app's native AppLimits and
 * notch-ring prefs when shipped under the original package) are preserved, keys unchanged.
 */

/** App settings (`settings` store) and the web app's localStorage keys. */
val Context.settingsStore: DataStore<Preferences> by preferencesDataStore("astra_settings",
    produceMigrations = { listOf(SharedPreferencesMigration(it, "astra_local_storage")) })

/** AppLimits (`grit_app_limits_v1`): limits JSON, resetHour, warnDay:<pkg>. */
val Context.appLimitsStore: DataStore<Preferences> by preferencesDataStore("grit_app_limits_v1_store",
    produceMigrations = { listOf(SharedPreferencesMigration(it, "grit_app_limits_v1")) })

/** Notch ring / focus pill (`grit_notch_ring`): enabled, pill_x_frac, pill_y_px. */
val Context.notchStore: DataStore<Preferences> by preferencesDataStore("grit_notch_ring_store",
    produceMigrations = { listOf(SharedPreferencesMigration(it, "grit_notch_ring")) })
