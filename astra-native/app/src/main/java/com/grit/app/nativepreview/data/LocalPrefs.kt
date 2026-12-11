package com.grit.app.nativepreview.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/** `grit_premium_appearance_v1` (window.GritPremium). */
@Immutable
data class AppearancePrefs(
    val glass: Boolean = true,
    val motion: Boolean = true,
    val haptics: Boolean = true,
    val celebration: Boolean = false,
    val intensity: String = "balanced",   // minimal | balanced | fluid
    val glassMode: String = "lite",       // off | lite | full (Phase 4; `glass` kept for compatibility)
) {
    /** --grit-motion multiplier. */
    val motionScale: Float get() = when (intensity) { "minimal" -> .55f; "fluid" -> 1.3f; else -> 1f }
}

/** `grit_progress_display_v1` (GritProgressPrefs). */
@Immutable
data class ProgressPrefs(
    val layout: String = "compact",       // compact | standard | detailed
    val period: Int = 7,                  // 7 | 14 | 30
    val graph: Boolean = true,
    val height: String = "auto",          // auto | small | medium | large
)

/**
 * DataStore-backed settings: the IndexedDB `settings` record (`app.*` keys) and the web app's
 * localStorage keys (same names). Values are cached in StateFlows for synchronous UI reads.
 */
class LocalPrefs private constructor(context: Context) {
    private val store = context.settingsStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object K {
        val appearance = stringPreferencesKey("grit_premium_appearance_v1")
        val progress = stringPreferencesKey("grit_progress_display_v1")
        val userName = stringPreferencesKey("grit_user_name")
        val themeCache = stringPreferencesKey("grit_theme_cache")
        val reminderIds = stringPreferencesKey("grit_scheduled_reminder_ids")
        val notifRequested = booleanPreferencesKey("notifications_permission_requested")
        val legacyImported = booleanPreferencesKey("legacy_import_v1_done")
        val webviewImported = booleanPreferencesKey("webview_import_v1_done")
        val webviewAttempts = intPreferencesKey("webview_import_v1_attempts")
        val theme = stringPreferencesKey("app.theme")
        val notificationsEnabled = booleanPreferencesKey("app.notificationsEnabled")
        val hasOnboarded = booleanPreferencesKey("app.hasOnboarded")
        val reminderSound = booleanPreferencesKey("app.reminderSound")
        val reminderVibration = booleanPreferencesKey("app.reminderVibration")
        val reminderFrequency = stringPreferencesKey("app.reminderFrequency")
        val dailyResetHour = intPreferencesKey("app.dailyResetHour")
    }

    private val initial: Preferences = runBlocking { store.data.first() }   // one small read before the first frame
    private val _appearance = MutableStateFlow(parseAppearance(initial[K.appearance]))
    val appearance: StateFlow<AppearancePrefs> = _appearance.asStateFlow()
    private val _progress = MutableStateFlow(parseProgress(initial[K.progress]))
    val progress: StateFlow<ProgressPrefs> = _progress.asStateFlow()
    @Volatile private var name = initial[K.userName] ?: ""
    @Volatile private var theme = initial[K.themeCache] ?: "light"

    var userName: String
        get() = name
        set(v) { name = v; write { it[K.userName] = v } }
    /** `grit_theme_cache`: read before the first frame. */
    var themeCache: String
        get() = theme
        set(v) { theme = v; write { it[K.themeCache] = v } }

    fun setAppearance(p: AppearancePrefs) {
        _appearance.value = p
        write { it[K.appearance] = JSONObject().put("glass", p.glassMode != "off").put("glassMode", p.glassMode).put("motion", p.motion)
            .put("haptics", p.haptics).put("celebration", p.celebration).put("intensity", p.intensity).toString() }
    }
    fun setProgress(p: ProgressPrefs) {
        _progress.value = p
        write { it[K.progress] = JSONObject().put("layout", p.layout).put("period", p.period).put("graph", p.graph).put("height", p.height).toString() }
    }

    // ---- IndexedDB `settings` record ----
    suspend fun readSettings(): AppSettings? {
        val p = store.data.first()
        if (p[K.hasOnboarded] == null && p[K.theme] == null) return null
        val d = AppSettings()
        return AppSettings(p[K.theme] ?: d.theme, p[K.notificationsEnabled] ?: d.notificationsEnabled, p[K.hasOnboarded] ?: d.hasOnboarded,
            p[K.reminderSound] ?: d.reminderSound, p[K.reminderVibration] ?: d.reminderVibration,
            p[K.reminderFrequency] ?: d.reminderFrequency, p[K.dailyResetHour] ?: d.dailyResetHour).normalized()
    }
    suspend fun writeSettings(s: AppSettings) = store.edit {
        it[K.theme] = s.theme; it[K.notificationsEnabled] = s.notificationsEnabled; it[K.hasOnboarded] = s.hasOnboarded
        it[K.reminderSound] = s.reminderSound; it[K.reminderVibration] = s.reminderVibration
        it[K.reminderFrequency] = s.reminderFrequency; it[K.dailyResetHour] = s.dailyResetHour
    }

    // ---- reminder bookkeeping (`grit_scheduled_reminder_ids`) ----
    suspend fun reminderIds(): List<Int> = runCatching {
        val a = org.json.JSONArray(store.data.first()[K.reminderIds] ?: "[]"); (0 until a.length()).map { a.getInt(it) } }.getOrDefault(emptyList())
    suspend fun setReminderIds(ids: List<Int>) = store.edit { it[K.reminderIds] = org.json.JSONArray(ids).toString() }
    suspend fun notificationsRequested() = store.data.first()[K.notifRequested] == true
    suspend fun setNotificationsRequested() = store.edit { it[K.notifRequested] = true }

    // ---- WebView (Capacitor app) migration ----
    suspend fun webviewImportDone() = store.data.first()[K.webviewImported] == true
    suspend fun setWebviewImportDone() = store.edit { it[K.webviewImported] = true }
    /** Counts an attempt and returns the new count. */
    suspend fun webviewImportAttempt(): Int { var n = 0; store.edit { n = (it[K.webviewAttempts] ?: 0) + 1; it[K.webviewAttempts] = n }; return n }
    /** The previous app's localStorage values, written under the same keys and re-read into the caches. */
    suspend fun importLocalStorage(values: Map<String, String>) {
        store.edit { p ->
            values["grit_user_name"]?.let { p[K.userName] = it }; values["grit_theme_cache"]?.let { p[K.themeCache] = it }
            values["grit_premium_appearance_v1"]?.let { p[K.appearance] = it }; values["grit_progress_display_v1"]?.let { p[K.progress] = it }
        }
        values["grit_user_name"]?.let { name = it }; values["grit_theme_cache"]?.let { theme = it }
        values["grit_premium_appearance_v1"]?.let { _appearance.value = parseAppearance(it) }
        values["grit_progress_display_v1"]?.let { _progress.value = parseProgress(it) }
    }

    // ---- legacy migration flag ----
    suspend fun legacyImported() = store.data.first()[K.legacyImported] == true
    suspend fun setLegacyImported() = store.edit { it[K.legacyImported] = true }

    private fun write(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) { scope.launch { store.edit { block(it) } } }

    private fun parseAppearance(raw: String?): AppearancePrefs {
        val o = runCatching { JSONObject(raw ?: "{}") }.getOrDefault(JSONObject()); val d = AppearancePrefs()
        fun b(k: String, def: Boolean) = if (o.opt(k) is Boolean) o.getBoolean(k) else def
        val i = o.optString("intensity", d.intensity)
        val glass = b("glass", d.glass)
        // Existing "Glass navigation" choice maps to Lite (on) / Off (off) until a mode is chosen.
        val mode = o.optString("glassMode").takeIf { it in listOf("off", "lite", "full") } ?: if (glass) "lite" else "off"
        return AppearancePrefs(glass, b("motion", d.motion), b("haptics", d.haptics), b("celebration", d.celebration),
            if (i in listOf("minimal", "balanced", "fluid")) i else d.intensity, mode)
    }
    private fun parseProgress(raw: String?): ProgressPrefs {
        val o = runCatching { JSONObject(raw ?: "{}") }.getOrDefault(JSONObject()); val d = ProgressPrefs()
        val l = o.optString("layout"); val p = o.optInt("period", -1); val h = o.optString("height")
        return ProgressPrefs(if (l in listOf("compact", "standard", "detailed")) l else d.layout, if (p in listOf(7, 14, 30)) p else d.period,
            if (o.opt("graph") is Boolean) o.getBoolean("graph") else true, if (h in listOf("auto", "small", "medium", "large")) h else "auto")
    }

    companion object {
        @Volatile private var instance: LocalPrefs? = null
        fun get(context: Context): LocalPrefs = instance ?: synchronized(this) {
            instance ?: LocalPrefs(context.applicationContext).also { instance = it }
        }
    }
}
