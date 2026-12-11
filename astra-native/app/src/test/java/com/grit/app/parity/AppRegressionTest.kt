package com.grit.app.parity

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import com.grit.app.nativepreview.MainActivity
import com.grit.app.nativepreview.data.AstraStore
import com.grit.app.nativepreview.data.LocalPrefs
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import com.grit.app.nativepreview.data.RecordStatus
import com.grit.app.nativepreview.platform.Blockers
import com.grit.app.nativepreview.ui.LaunchGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Whole-app regression on the JVM (Robolectric + Compose UI test): drives the real MainActivity
 * through onboarding, navigation, commitment tracking, progress, settings, glass modes, Shield and
 * activity recreation, asserting both the UI and the persisted state. Not a substitute for device tests.
 *
 * Input: real touch injection while glass is Off. Robolectric's LEGACY graphics does not implement
 * Path.op, so Compose hit testing inside a Generic outline (Kyant continuous-corner clip, used by
 * glass surfaces) always misses; NATIVE graphics fixes that but cannot compile the AGSL lens shader.
 * While glass is Lite/Full, or inside a sheet (continuous-corner clip), clicks therefore go through
 * the semantics OnClick action (same handler).
 * [GlassHitTestNativeTest] verifies touch hit testing through that outline under NATIVE graphics.
 */
@RunWith(RobolectricTestRunner::class)
// Pixel-class screen: Robolectric's default 320×470 px puts in-content buttons under the floating nav.
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class AppRegressionTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val store get() = AstraStore.get(ctx)
    private val prefs get() = LocalPrefs.get(ctx)
    private val tab = { label: String -> hasText(label).and(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)) }
    private lateinit var scenario: ActivityScenario<MainActivity>

    /** Touch is reliable unless an ancestor clips to a Generic outline (glass, Kyant continuous corners): no Path.op in LEGACY. */
    private fun SemanticsNodeInteraction.touchable(): Boolean {
        if (prefs.appearance.value.glassMode != "off") return false
        var n: androidx.compose.ui.semantics.SemanticsNode? = fetchSemanticsNode()
        while (n != null) {
            val shape = n.config.getOrElseNullable(SemanticsProperties.Shape) { null }
            if (shape != null && shape.createOutline(Size(100f, 100f), LayoutDirection.Ltr, Density(1f)) is Outline.Generic) return false
            n = n.parent
        }
        return true
    }
    private fun SemanticsNodeInteraction.tap(): SemanticsNodeInteraction =
        if (touchable()) performClick() else performSemanticsAction(SemanticsActions.OnClick)
    private fun waitText(t: String, ms: Long = 10_000) = try {
        rule.waitUntil(ms) { rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: Throwable) { println(rule.onRoot().printToString(Int.MAX_VALUE)); throw AssertionError("text not found: $t", e) }
    private fun SemanticsNodeInteraction.scrollIfNested(): SemanticsNodeInteraction {
        var p = fetchSemanticsNode().parent
        while (p != null) { if (SemanticsActions.ScrollBy in p.config) return performScrollTo(); p = p.parent }
        return this
    }
    private fun click(t: String) { waitText(t); rule.onAllNodesWithText(t, substring = true)[0].scrollIfNested().tap(); rule.waitForIdle() }
    private fun clickDesc(d: String) { rule.onNodeWithContentDescription(d).scrollIfNested().tap(); rule.waitForIdle() }
    private fun go(label: String) { rule.onNode(tab(label)).tap(); rule.waitForIdle() }
    private fun waitFor(ms: Long = 10_000, cond: () -> Boolean) = rule.waitUntil(ms) { cond() }

    @Test fun fullRegression() {
        prefs.setAppearance(prefs.appearance.value.copy(glassMode = "off"))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        // ---- cold launch: two-second launch overlay, then onboarding
        // The test clock waits for finite animations: the cold launch must have held the frame clock
        // for its full 2 s (no other 2 s animation exists at start), then marked itself finished.
        rule.waitForIdle()
        waitFor { LaunchGate.finished }
        assertTrue("cold launch shorter than 2 s: ${rule.mainClock.currentTime} ms", rule.mainClock.currentTime >= 2_000)
        assertTrue(rule.onAllNodes(hasContentDescription("Loading Astra")).fetchSemanticsNodes().isEmpty())
        rule.waitUntil(10_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Continue").assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextInput("tester")
        clickDesc("Continue")
        waitText("Tester,\nfind your clear current.")
        assertEquals("Tester", prefs.userName)
        waitFor { store.state.value.settings.hasOnboarded }
        rule.onNodeWithText("STILL WATER").assertExists()

        // ---- create a duration commitment (defaults 1 hr / 30 days) → detail screen
        click("New commitment")
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("Study")
        click("Start Commitment")
        waitText("HISTORY")
        val study = store.state.value.commitments.single { it.name == "Study" }
        assertEquals(3600L, study.dailyTargetSeconds); assertEquals(30, study.durationDays)
        assertEquals(30, store.state.value.recordsFor(study.id).size)
        waitText("Commitment created")

        // ---- Today: start → in progress → pause → resume → stop
        go("Today"); waitText("Study"); rule.onNodeWithText("NOT STARTED").assertExists()
        click("Start"); waitText("IN PROGRESS"); assertNotNull(store.state.value.timer)
        click("Pause"); waitText("Resume"); assertEquals("paused", store.state.value.timer!!.status.name)
        click("Resume"); waitText("Pause")
        click("Lens"); waitText("FLOWING"); rule.onNodeWithText("Stop").assertExists()
        click("Stop"); waitText("Confirm stop"); click("Confirm stop")
        waitFor { store.state.value.timer == null }
        go("Today")

        // ---- completion-type commitment: Complete toggles DONE
        go("Commitments"); click("New commitment")
        // A route that left history opens fresh (the web form remounts): no leftover "Study".
        rule.onAllNodes(hasSetTextAction())[0].assert(hasText("Study").not())
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("Walk")
        click("COMPLETION"); waitText("Start Commitment"); click("Start Commitment"); waitText("HISTORY")
        val walk = store.state.value.commitments.singleOrNull { it.name == "Walk" }
        assertNotNull("Walk not created: ${store.state.value.commitments.map { it.name }}", walk)
        go("Today"); waitText("Walk"); click("Complete")
        waitFor { store.state.value.dayRecords.any { r -> r.commitmentId == walk!!.id && r.status == RecordStatus.DONE } }
        waitText("Completed")

        // ---- Progress: summary + filter sheet
        go("Progress"); waitText("COMPLETION"); rule.onNodeWithText("CONSISTENCY").assertExists()
        rule.onNode(hasContentDescription("Filter by commitment: Overall progress")).tap(); rule.waitForIdle()
        click("Walk"); waitFor { rule.onAllNodes(hasContentDescription("Filter by commitment: Walk")).fetchSemanticsNodes().isNotEmpty() }

        // ---- Commitments: delete with confirmation
        go("Commitments"); waitText("Study")
        clickDesc("Delete Study")
        click("Delete permanently")
        waitFor { store.state.value.commitments.none { it.name == "Study" } }
        assertTrue(store.state.value.dayRecords.none { it.commitmentId == study.id })

        // ---- Settings: theme, glass modes, persisted
        clickDesc("Settings"); waitText("Settings")
        click("APPEARANCE")
        clickDesc("Dark theme")
        waitFor { store.state.value.settings.theme == "dark" }
        for (mode in listOf("Lite", "Full", "Off")) {
            click(mode); waitFor { LocalPrefs.get(ctx).appearance.value.glassMode == mode.lowercase() }
            go("Today"); waitText("Walk"); go("Progress"); waitText("COMPLETION"); go("Shield"); waitText("Distraction blockers".uppercase())
            clickDesc("Settings"); waitText("APPEARANCE")
            if (rule.onAllNodesWithText("Glass").fetchSemanticsNodes().isEmpty()) click("APPEARANCE")
            waitText("Glass")
        }
        clickDesc("Dark theme")
        waitFor { store.state.value.settings.theme == "light" }

        // ---- Shield: blocker switch writes the original marker channel; App Limits picker → editor → card
        go("Shield"); waitText("Block Instagram Reels")
        val nm = ctx.getSystemService(NotificationManager::class.java)
        clickDesc("Block Instagram Reels")
        waitFor { nm.getNotificationChannel(Blockers.INSTAGRAM) != null }
        clickDesc("Block Instagram Reels")
        waitFor { nm.getNotificationChannel(Blockers.INSTAGRAM) == null }
        val cn = ComponentName("com.example.alpha", "com.example.alpha.Main")
        shadowOf(ctx.packageManager).addActivityIfNotPresent(cn)
        shadowOf(ctx.packageManager).addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        waitText("+ Add app limit"); click("+ Add app limit"); waitText("Choose an app")
        click("com.example.alpha"); waitText("Save limit"); click("Save limit")
        waitFor { com.grit.app.AppLimits.limits(ctx).has("com.example.alpha") }
        assertEquals(30, com.grit.app.AppLimits.limits(ctx).getJSONObject("com.example.alpha").getInt("minutes"))

        // ---- system Back pops history (Shield → Settings); recreation keeps route + data and never replays the launch
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        waitText("APPEARANCE")
        scenario.recreate(); rule.waitForIdle()
        assertTrue("launch replayed after recreation", rule.onAllNodes(hasContentDescription("Loading Astra")).fetchSemanticsNodes().isEmpty())
        waitText("APPEARANCE")
        waitFor { store.state.value.commitments.any { it.name == "Walk" } }
        assertFalse(store.state.value.loading); assertNull(store.state.value.error)
        scenario.close()
    }
}
