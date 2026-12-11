package com.grit.app.parity

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.grit.app.AppLimits
import com.grit.app.nativepreview.TimesUpActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The App Limits "Time's up" screen: shown only while blocked, single Return to Home action. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimesUpScreenTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val pkg = "com.example.alpha"

    private fun limitApp() {
        val cn = ComponentName(pkg, "$pkg.Main"); val pm = shadowOf(ctx.packageManager)
        pm.addActivityIfNotPresent(cn); pm.addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        AppLimits.put(ctx, pkg, 1, true)
    }
    /** Block state as the service leaves it after the limit is reached (usage 2 min of 1 min). */
    @Suppress("UNCHECKED_CAST")
    private fun block() {
        val until = AppLimits.nextReset(ctx, System.currentTimeMillis()); val k = AppLimits::class.java
        (k.getDeclaredField("blockedUntil").apply { isAccessible = true }.get(null) as MutableMap<String, Long>)[pkg] = until
        (k.getDeclaredField("usedFloor").apply { isAccessible = true }.get(null) as MutableMap<String, LongArray>)[pkg] = longArrayOf(until, 120_000L, 120_000L)
        assertTrue(AppLimits.isBlocked(ctx, pkg, System.currentTimeMillis()))
    }

    private fun activity(sc: ActivityScenario<TimesUpActivity>): TimesUpActivity { var a: TimesUpActivity? = null; sc.onActivity { a = it }; return a!! }

    @Test fun timesUpReturnsHome() {
        limitApp(); block()
        ActivityScenario.launch<TimesUpActivity>(TimesUpActivity.intent(ctx, pkg)).use { sc ->
            rule.waitForIdle(); val act = activity(sc)
            assertEquals(pkg, TimesUpActivity.showing)
            rule.onNodeWithText("Time's up").assertExists()
            rule.onNodeWithText("Return to Home").performClick(); rule.waitForIdle()
            val next = shadowOf(ctx).nextStartedActivity
            assertTrue("home intent", next.hasCategory(Intent.CATEGORY_HOME))
            assertTrue(act.isFinishing)
        }
    }

    @Test fun backAlsoGoesHome() {
        limitApp(); block()
        ActivityScenario.launch<TimesUpActivity>(TimesUpActivity.intent(ctx, pkg)).use { sc ->
            rule.waitForIdle(); val act = activity(sc)
            sc.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
            assertTrue(shadowOf(ctx).nextStartedActivity.hasCategory(Intent.CATEGORY_HOME))
            assertTrue(act.isFinishing)
        }
    }

    @Test fun closesWhenNoLongerBlocked() {
        limitApp(); block()
        AppLimits.put(ctx, pkg, 5, true)   // extended in Astra above today's usage
        ActivityScenario.launch<TimesUpActivity>(TimesUpActivity.intent(ctx, pkg)).use { sc ->
            rule.waitForIdle(); assertTrue("unlocked: closes itself", activity(sc).isFinishing)
        }
    }
}
