package com.grit.app.nativepreview

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import com.grit.app.nativepreview.ui.AstraDark
import com.grit.app.nativepreview.ui.AstraLaunchOverlay
import com.grit.app.nativepreview.ui.AstraLight
import com.grit.app.nativepreview.ui.AstraShell
import com.grit.app.nativepreview.ui.LaunchGate
import com.grit.app.nativepreview.ui.LocalAstraColors

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("astra_native_preview", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Like the installed app: Daylight by default, the user's saved choice otherwise
        // (not the system setting). Applied before the first frame to avoid a colour flash.
        var dark = prefs.getString(KEY_THEME, "light") == "dark"
        applyWindow(dark)
        val reducedMotion = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        setContent {
            var isDark by remember { mutableStateOf(dark) }
            var launching by remember { mutableStateOf(true) }
            val colors = if (isDark) AstraDark else AstraLight
            CompositionLocalProvider(LocalAstraColors provides colors) {
                Box(Modifier.fillMaxSize()) {
                    AstraShell(colors, reducedMotion, onToggleTheme = {
                        isDark = !isDark; dark = isDark
                        prefs.edit().putString(KEY_THEME, if (isDark) "dark" else "light").apply()
                        applyWindow(isDark)
                    })
                    if (launching && !LaunchGate.finished) AstraLaunchOverlay(colors, reducedMotion) { launching = false }
                }
            }
        }
    }

    override fun onStop() {
        // Leaving during the launch animation dismisses it; it never replays on return.
        LaunchGate.finish()
        super.onStop()
    }

    private fun applyWindow(dark: Boolean) {
        val c = if (dark) AstraDark else AstraLight
        window.setBackgroundDrawable(ColorDrawable(c.fieldA.toArgb()))
        val transparent = android.graphics.Color.TRANSPARENT
        val style = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    private companion object { const val KEY_THEME = "theme" }
}
