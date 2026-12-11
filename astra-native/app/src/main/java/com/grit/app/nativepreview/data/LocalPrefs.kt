package com.grit.app.nativepreview.data

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** `grit_premium_appearance_v1` (window.GritPremium). */
@Immutable
data class AppearancePrefs(
    val glass: Boolean = true,
    val motion: Boolean = true,
    val haptics: Boolean = true,
    val celebration: Boolean = false,
    val intensity: String = "balanced",   // minimal | balanced | fluid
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

/** The installed app's localStorage keys, kept as separate preference keys with the same names. */
class LocalPrefs private constructor(context: Context) {
    private val sp = context.getSharedPreferences("astra_local_storage", Context.MODE_PRIVATE)

    private val _appearance = MutableStateFlow(readAppearance())
    val appearance: StateFlow<AppearancePrefs> = _appearance.asStateFlow()
    private val _progress = MutableStateFlow(readProgress())
    val progress: StateFlow<ProgressPrefs> = _progress.asStateFlow()

    var userName: String
        get() = sp.getString("grit_user_name", "") ?: ""
        set(v) { sp.edit().putString("grit_user_name", v).apply() }
    /** `grit_theme_cache`: read before the first frame. */
    var themeCache: String
        get() = sp.getString("grit_theme_cache", "light") ?: "light"
        set(v) { sp.edit().putString("grit_theme_cache", v).apply() }

    fun setAppearance(p: AppearancePrefs) {
        _appearance.value = p
        sp.edit().putString("grit_premium_appearance_v1", JSONObject().put("glass", p.glass).put("motion", p.motion)
            .put("haptics", p.haptics).put("celebration", p.celebration).put("intensity", p.intensity).toString()).apply()
    }
    fun setProgress(p: ProgressPrefs) {
        _progress.value = p
        sp.edit().putString("grit_progress_display_v1", JSONObject().put("layout", p.layout).put("period", p.period)
            .put("graph", p.graph).put("height", p.height).toString()).apply()
    }

    private fun json(key: String) = runCatching { JSONObject(sp.getString(key, null) ?: "{}") }.getOrDefault(JSONObject())
    private fun readAppearance(): AppearancePrefs {
        val o = json("grit_premium_appearance_v1"); val d = AppearancePrefs()
        fun b(k: String, def: Boolean) = if (o.opt(k) is Boolean) o.getBoolean(k) else def
        val i = o.optString("intensity", d.intensity)
        return AppearancePrefs(b("glass", d.glass), b("motion", d.motion), b("haptics", d.haptics), b("celebration", d.celebration),
            if (i in listOf("minimal", "balanced", "fluid")) i else d.intensity)
    }
    private fun readProgress(): ProgressPrefs {
        val o = json("grit_progress_display_v1"); val d = ProgressPrefs()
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
