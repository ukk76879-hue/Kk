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
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import com.grit.app.nativepreview.data.AstraStore
import com.grit.app.nativepreview.data.LocalPrefs
import com.grit.app.nativepreview.screens.*
import com.grit.app.nativepreview.ui.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = AstraStore.get(this); val prefs = LocalPrefs.get(this)
        // `grit_theme_cache`: the saved theme is applied before the first frame (Daylight by default).
        applyWindow(prefs.themeCache == "dark")
        val systemReduced = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        setContent {
            val state by store.state.collectAsStateWithLifecycle(); val appearance by prefs.appearance.collectAsStateWithLifecycle()
            val dark = if (state.loading) prefs.themeCache == "dark" else state.settings.theme == "dark"
            LaunchedEffect(dark, state.loading) { if (!state.loading) { prefs.themeCache = if (dark) "dark" else "light"; applyWindow(dark) } }
            var launching by remember { mutableStateOf(true) }
            val colors = if (dark) AstraDark else AstraLight
            val glassMode = when (appearance.glassMode) { "off" -> GlassMode.Off; "full" -> GlassMode.Full; else -> GlassMode.Lite }
            // System "Remove animations" and the app's Fluid animations switch both reduce motion.
            val motion = remember(systemReduced, appearance.motion, appearance.intensity) { AstraMotionEnv(systemReduced || !appearance.motion, appearance.motionScale) }
            val view = LocalView.current
            val haptics = remember(view, appearance.haptics, motion.reduced) { AstraHaptics(view, appearance.haptics && !motion.reduced) }
            val scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalAstraColors provides colors, LocalMotion provides motion, LocalHaptics provides haptics,
                LocalStore provides store, LocalPrefsStore provides prefs) {
                Box(Modifier.fillMaxSize()) {
                    when {
                        state.loading -> AppLoading()
                        !state.settings.hasOnboarded -> GlassScaffold(glassMode, content = {
                            WelcomeScreen { scope.launch { store.updateSettings { it.copy(hasOnboarded = true) } } } }, chrome = {})
                        else -> AstraShell(dark, glassMode, onToggleTheme = { scope.launch { store.updateSettings { it.copy(theme = if (dark) "light" else "dark") } } }) { route ->
                            when {
                                route == Routes.Today -> TodayScreen()
                                route == Routes.Timer -> TimerScreen()
                                route == Routes.Commitments -> CommitmentsScreen()
                                route == Routes.New -> NewCommitmentScreen()
                                route.startsWith("commitments/") -> CommitmentDetailScreen(route.removePrefix("commitments/"))
                                route == Routes.Progress -> ProgressScreen()
                                route == Routes.Shield -> ShieldScreen()
                                route == Routes.Settings -> SettingsScreen()
                            }
                        }
                    }
                    if (launching && !LaunchGate.finished) AstraLaunchOverlay(colors, motion.reduced) { launching = false }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // `resume` listener: reschedule reminders; `visibilitychange`: re-sync the focus pill.
        AstraStore.get(this).onResume()
    }

    override fun onStop() {
        // Leaving during the launch animation dismisses it; it never replays on return from recents.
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
}
