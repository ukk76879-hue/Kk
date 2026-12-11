package com.grit.app.parity

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.grit.app.nativepreview.ui.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle

/** Glass controls must stay clickable in every glass mode (elastic gesture observes, never consumes). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlassInteractionTest {
    @get:Rule val rule = createComposeRule()

    @Test fun clicksReachGlassControlsInAllModes() {
        val mode = androidx.compose.runtime.mutableStateOf(GlassMode.Off)
        val icon = mutableIntStateOf(0); val btn = mutableIntStateOf(0); val sw = mutableIntStateOf(0)
        rule.setContent {
            CompositionLocalProvider(LocalAstraColors provides AstraLight) {
                GlassScaffold(mode.value, content = {
                    Column {
                        IconCircleButton(AstraIcons.ArrowRight, "Icon", { icon.intValue++ }, background = SolidColor(AstraLight.ctaTop))
                        AstraButton("Button", { btn.intValue++ }, kind = BtnKind.Primary)
                        AstraSwitch(false, { sw.intValue++ }, "Switch")
                    }
                }, chrome = {})
            }
        }
        GlassMode.entries.forEachIndexed { i, m ->
            mode.value = m; rule.waitForIdle()
            rule.onNodeWithContentDescription("Icon").performClick()
            rule.onNodeWithText("Button").performClick()
            rule.onNodeWithContentDescription("Switch").performClick()
            rule.waitForIdle()
            assertEquals("icon $m", i + 1, icon.intValue); assertEquals("button $m", i + 1, btn.intValue); assertEquals("switch $m", i + 1, sw.intValue)
        }
    }

    @Test fun buttonEnabledLaterStillClicks() {
        val enabled = androidx.compose.runtime.mutableStateOf(false); val n = mutableIntStateOf(0)
        rule.setContent {
            CompositionLocalProvider(LocalAstraColors provides AstraLight) {
                GlassScaffold(GlassMode.Lite, content = {
                    IconCircleButton(AstraIcons.ArrowRight, "Go", { n.intValue++ }, background = SolidColor(AstraLight.ctaTop), enabled = enabled.value)
                }, chrome = {})
            }
        }
        rule.onNodeWithContentDescription("Go").performClick(); rule.waitForIdle(); assertEquals(0, n.intValue)
        enabled.value = true; rule.waitForIdle()
        rule.onNodeWithContentDescription("Go").performClick(); rule.waitForIdle(); assertEquals(1, n.intValue)
    }
}

/**
 * Touch hit testing through the Kyant continuous-corner outline (Outline.Generic) used by glass
 * cards. Needs NATIVE graphics: LEGACY Robolectric has no Path.op, so Generic outlines never hit there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassHitTestNativeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun touchesReachContentInsideGlassShapes() {
        val n = mutableIntStateOf(0)
        rule.setContent {
            Column {
                for ((i, shape) in listOf(RoundedRectangle(AstraDimens.radiusLg), Capsule()).withIndex())
                    Box(Modifier.size(200.dp).clip(shape)) {
                        Box(Modifier.size(100.dp).clickable { n.intValue++ }.semantics { contentDescription = "T$i" })
                    }
            }
        }
        rule.onNodeWithContentDescription("T0").performClick(); rule.onNodeWithContentDescription("T1").performClick(); rule.waitForIdle()
        assertEquals(2, n.intValue)
    }
}
