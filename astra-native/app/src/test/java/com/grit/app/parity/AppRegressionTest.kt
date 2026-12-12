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
 * through onboarding, navigation, commitment tracking, progress, settings, Shield and activity
 * recreation with real touch injection, asserting both the UI and the persisted state. Not a
 * substitute for device tests.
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

    private fun SemanticsNodeInteraction.tap(): SemanticsNodeInteraction = performClick()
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
    // Journey checkpoints also contain "Start"; only a button may start or complete a task.
    private fun taskButton(label: String) {
        val button = hasText(label).and(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        rule.waitUntil(10_000) { rule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(button).scrollIfNested().tap()
        rule.waitForIdle()
    }
    private fun taskTab(label: String) {
        val matcher = hasText(label).and(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        rule.waitUntil(10_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(matcher).scrollIfNested().tap()
        rule.waitForIdle()
    }
    private fun waitFor(ms: Long = 10_000, cond: () -> Boolean) = rule.waitUntil(ms) { cond() }

    @Test fun fullRegression() {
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
        waitText("Tester,")
        assertEquals("Tester", prefs.userName)
        waitFor { store.state.value.settings.hasOnboarded }
        waitText("Begin your journey.")

        // ---- create a duration commitment (defaults 1 hr / 30 days) → Today
        click("New commitment")
        rule.onNode(hasSetTextAction().and(hasContentDescription("Commitment Name"))).performTextInput("Study")
        clickDesc("Start Commitment")
        // The form itself contains the typed name; wait for the asynchronous Room write and actual Today route.
        waitFor { store.state.value.commitments.any { it.name == "Study" } }
        waitFor { rule.onAllNodes(hasContentDescription("Duration journey: 0 of 1 complete")).fetchSemanticsNodes().isNotEmpty() }
        waitText("Study")
        val study = store.state.value.commitments.single { it.name == "Study" }
        assertEquals(3600L, study.dailyTargetSeconds); assertEquals(30, study.durationDays)
        assertEquals(30, store.state.value.recordsFor(study.id).size)
        waitText("Commitment created")

        // ---- Today: start → in progress → pause → resume → stop
        go("Today"); taskTab("Duration"); waitText("Study"); rule.onNodeWithText("NOT STARTED").assertExists()
        taskButton("Start"); waitText("IN PROGRESS"); assertNotNull(store.state.value.timer)
        click("Pause"); waitText("Resume"); assertEquals("paused", store.state.value.timer!!.status.name)
        click("Resume"); waitText("Pause")
        click("Lens"); waitText("FLOWING"); rule.onNodeWithText("Stop").assertExists()
        click("Stop"); waitText("Confirm stop"); click("Confirm stop")
        waitFor { store.state.value.timer == null }
        go("Today")

        // ---- completion-type commitment: Complete toggles DONE
        go("Commitments"); click("New commitment")
        // A route that left history opens fresh (the web form remounts): no leftover "Study".
        rule.onNode(hasSetTextAction().and(hasContentDescription("Commitment Name"))).assert(hasText("Study").not())
        rule.onNode(hasSetTextAction().and(hasContentDescription("Commitment Name"))).performTextInput("Walk")
        click("COMPLETION"); waitText("Start Commitment"); clickDesc("Start Commitment")
        waitFor { store.state.value.commitments.any { it.name == "Walk" } }
        waitFor { rule.onAllNodes(hasContentDescription("Completion journey: 0 of 1 complete")).fetchSemanticsNodes().isNotEmpty() }
        waitText("Walk")
        val walk = store.state.value.commitments.singleOrNull { it.name == "Walk" }
        assertNotNull("Walk not created: ${store.state.value.commitments.map { it.name }}", walk)
        go("Today"); taskTab("Completion"); waitText("Walk"); taskButton("Complete")
        waitFor { store.state.value.dayRecords.any { r -> r.commitmentId == walk!!.id && r.status == RecordStatus.DONE } }
        waitText("Completed")
        waitFor { rule.onAllNodes(hasContentDescription("Completion journey: 1 of 1 complete")).fetchSemanticsNodes().isNotEmpty() }
        taskTab("Duration"); waitText("Study")
        assertTrue(rule.onAllNodesWithText("Walk", substring = false).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodes(hasContentDescription("Completion journey: 1 of 1 complete")).fetchSemanticsNodes().isEmpty())
        rule.onNode(hasContentDescription("Duration journey: 0 of 1 complete")).assertExists()
        taskTab("Completion"); waitText("Walk")
        assertTrue(rule.onAllNodesWithText("Study", substring = false).fetchSemanticsNodes().isEmpty())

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

        // ---- Settings: theme persisted, single visual configuration (no glass / intensity settings)
        clickDesc("Settings"); waitText("Settings")
        click("APPEARANCE")
        clickDesc("Switch to Deep theme")
        waitFor { store.state.value.settings.theme == "dark" }
        assertTrue(rule.onAllNodesWithText("Fluid animations").fetchSemanticsNodes().isEmpty())
        waitText("Glass Effect")
        clickDesc("Glass Effect"); waitFor { !prefs.appearance.value.glassEnabled }
        clickDesc("Glass Effect"); waitFor { prefs.appearance.value.glassEnabled }
        assertTrue(rule.onAllNodesWithText("Animation intensity").fetchSemanticsNodes().isEmpty())
        go("Today"); taskTab("Completion"); waitText("Walk"); go("Progress"); waitText("COMPLETION"); go("Shield"); waitText("Distraction blockers".uppercase())
        clickDesc("Settings"); waitText("APPEARANCE")
        clickDesc("Switch to Daylight theme")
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
