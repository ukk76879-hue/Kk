package com.grit.app.parity

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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

/** Touch input reaches every control type inside the app scaffold, including a button enabled later. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InteractionTest {
    @get:Rule val rule = createComposeRule()

    @Test fun clicksReachControls() {
        val icon = mutableIntStateOf(0); val btn = mutableIntStateOf(0); val sw = mutableIntStateOf(0)
        rule.setContent {
            CompositionLocalProvider(LocalAstraColors provides AstraLight) {
                AstraScaffold(content = {
                    Column {
                        Lens { IconCircleButton(AstraIcons.ArrowRight, "Icon", { icon.intValue++ }, background = SolidColor(AstraLight.ctaTop)) }
                        AstraButton("Button", { btn.intValue++ }, kind = BtnKind.Primary)
                        AstraSwitch(false, { sw.intValue++ }, "Switch")
                    }
                }, chrome = {})
            }
        }
        repeat(3) {
            rule.onNodeWithContentDescription("Icon").performClick()
            rule.onNodeWithText("Button").performClick()
            rule.onNodeWithContentDescription("Switch").performClick()
        }
        rule.waitForIdle()
        assertEquals(3, icon.intValue); assertEquals(3, btn.intValue); assertEquals(3, sw.intValue)
    }

    @Test fun buttonEnabledLaterStillClicks() {
        val enabled = mutableStateOf(false); val n = mutableIntStateOf(0)
        rule.setContent {
            CompositionLocalProvider(LocalAstraColors provides AstraLight) {
                AstraScaffold(content = {
                    IconCircleButton(AstraIcons.ArrowRight, "Go", { n.intValue++ }, background = SolidColor(AstraLight.ctaTop), enabled = enabled.value)
                }, chrome = {})
            }
        }
        rule.onNodeWithContentDescription("Go").performClick(); rule.waitForIdle(); assertEquals(0, n.intValue)
        enabled.value = true; rule.waitForIdle()
        rule.onNodeWithContentDescription("Go").performClick(); rule.waitForIdle(); assertEquals(1, n.intValue)
    }
}
