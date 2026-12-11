package com.grit.app.nativepreview

import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grit.app.AppLimits
import com.grit.app.nativepreview.data.LocalPrefs
import com.grit.app.nativepreview.ui.*

/**
 * App Limits "Time's up" screen, started by the accessibility service over a blocked app in its own
 * task (no history, not in recents). The only action is Return to Home: no snooze, no bypass, no
 * extension (limits change only in Astra › Shield › App Limits). It closes itself at the daily reset.
 */
class TimesUpActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private val resetClose = Runnable { finish() }
    private var pkg by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra(EXTRA_PKG).orEmpty()
        val dark = LocalPrefs.get(this).themeCache == "dark"; val colors = if (dark) AstraDark else AstraLight
        window.setBackgroundDrawable(ColorDrawable(colors.fieldA.toArgb()))
        val bars = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = goHome() })
        setContent {
            CompositionLocalProvider(LocalAstraColors provides colors) { TimesUp(colors, label(pkg), minutes(pkg), unlockLabel(unlockAt()), ::goHome) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent)
        pkg = intent.getStringExtra(EXTRA_PKG).orEmpty()
    }

    override fun onResume() {
        super.onResume(); showing = pkg
        // Unlocked meanwhile (limit raised in Astra, or reset passed): close and reveal the app.
        val now = System.currentTimeMillis(); val until = AppLimits.blockedUntil(this, pkg, now)
        if (until == null) { finish(); return }
        handler.removeCallbacks(resetClose); handler.postDelayed(resetClose, until - now)
    }

    override fun onPause() { if (showing == pkg) showing = null; handler.removeCallbacks(resetClose); super.onPause() }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun label(p: String) = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString() } catch (_: Exception) { "This app" }
    private fun minutes(p: String) = AppLimits.limits(this).optJSONObject(p)?.optInt("minutes") ?: 0
    private fun unlockAt() = AppLimits.blockedUntil(this, pkg, System.currentTimeMillis()) ?: AppLimits.nextReset(this, System.currentTimeMillis())
    private fun unlockLabel(t: Long) = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(t))

    companion object {
        const val EXTRA_PKG = "com.grit.app.extra.BLOCKED_PACKAGE"
        /** Package whose Time's up screen is in front (read by the service on the main thread). */
        @Volatile var showing: String? = null
            private set

        fun intent(c: Context, pkg: String): Intent = Intent(c, TimesUpActivity::class.java).putExtra(EXTRA_PKG, pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
    }
}

private fun fmtLimit(m: Int): String = when { m <= 0 -> ""; m % 60 == 0 -> "${m / 60} h"; m > 60 -> "${m / 60} h ${m % 60} min"; else -> "$m min" }

@androidx.compose.runtime.Composable
private fun TimesUp(c: AstraColors, app: String, minutes: Int, reset: String, onHome: () -> Unit) {
    Box(Modifier.fillMaxSize().background(cssLinearGradient(145f, c.launchStart, c.launchEnd)).padding(28.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AstraIconView(AstraIcons.Star, c.astraInk, 43.dp)
            Eyebrow("Daily app limit")
            Txt("Time's up", AstraType.display(38.sp, c.ink), align = TextAlign.Center)
            val limit = fmtLimit(minutes).let { if (it.isEmpty()) "" else " of $it" }
            Txt("$app reached today's limit$limit. It unlocks at $reset. Limits can be changed in Astra › Shield › App Limits.",
                AstraType.body(c.muted, 14.sp, lineHeight = 1.5f), align = TextAlign.Center)
            AstraButton("Return to Home", onHome, Modifier.padding(top = 10.dp), kind = BtnKind.Primary, size = BtnSize.Large)
        }
    }
}
