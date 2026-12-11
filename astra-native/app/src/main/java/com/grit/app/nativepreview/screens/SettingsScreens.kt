package com.grit.app.nativepreview.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grit.app.nativepreview.data.ReminderFrequencies
import com.grit.app.nativepreview.data.capitalizeName
import com.grit.app.nativepreview.data.hourLabel
import com.grit.app.nativepreview.ui.*
import kotlinx.coroutines.launch

private val FrequencyLabels = mapOf("EVERY_1H" to "Every 1 hour", "EVERY_2H" to "Every 2 hours", "EVERY_3H" to "Every 3 hours",
    "EVERY_4H" to "Every 4 hours", "EVERY_5H" to "Every 5 hours")

/** `No` Settings screen. */
@Composable
fun SettingsScreen() {
    val store = LocalStore.current; val prefs = LocalPrefsStore.current; val c = astraColors(); val scope = rememberCoroutineScope()
    val s by store.state.collectAsState(); val ap by prefs.appearance.collectAsState(); val gp by prefs.progress.collectAsState()
    val st = s.settings
    fun update(f: (com.grit.app.nativepreview.data.AppSettings) -> com.grit.app.nativepreview.data.AppSettings) = scope.launch { store.updateSettings(f) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Txt("Settings", AstraType.display(30.sp, c.ink), Modifier.padding(top = 8.dp, bottom = 4.dp))
        Accordion("Appearance") {
            SwitchRow("Dark theme", st.theme == "dark", { on -> update { it.copy(theme = if (on) "dark" else "light") } }, divider = false)
            // GritPremiumSettings
            SwitchRow("Glass navigation", ap.glass, { prefs.setAppearance(ap.copy(glass = it)) })
            NotConnected("Glass rendering arrives with the Kyant0 glass phase; the choice is saved.")
            SwitchRow("Fluid animations", ap.motion, { prefs.setAppearance(ap.copy(motion = it)) })
            SwitchRow("Haptic feedback", ap.haptics, { prefs.setAppearance(ap.copy(haptics = it)) })
            SwitchRow("Celebration effects", ap.celebration, { prefs.setAppearance(ap.copy(celebration = it)) })
            SettingsRow("Animation intensity") {
                Row(Modifier.clip(RoundedCornerShape(50)).background(c.surfaceSunk).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    listOf("minimal", "balanced", "fluid").forEach { v ->
                        val on = ap.intensity == v
                        Txt(v.replaceFirstChar { it.uppercase() }, AstraType.body(if (on) c.accentDeep else c.muted, 12.sp, FontWeight.SemiBold, 1.2f),
                            Modifier.clip(RoundedCornerShape(50)).background(if (on) c.surfaceStrong else Color.Transparent)
                                .pressable(role = Role.Button, label = v) { prefs.setAppearance(ap.copy(intensity = v)) }.semantics { selected = on }
                                .padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
            // GritProgressSettings
            SettingsRow("Progress layout") { SelectField(gp.layout, listOf(Option("compact", "Compact"), Option("standard", "Standard"), Option("detailed", "Detailed")),
                { prefs.setProgress(gp.copy(layout = it)) }, "Progress layout") }
            SettingsRow("Graph period") { SelectField(gp.period, listOf(Option(7, "7 days"), Option(14, "14 days"), Option(30, "30 days")),
                { prefs.setProgress(gp.copy(period = it)) }, "Graph period") }
            SwitchRow("Show activity graph", gp.graph, { prefs.setProgress(gp.copy(graph = it)) })
            SettingsRow("Graph height") { SelectField(gp.height, listOf(Option("auto", "Auto"), Option("small", "Small"), Option("medium", "Medium"), Option("large", "Large")),
                { prefs.setProgress(gp.copy(height = it)) }, "Graph height") }
        }
        FocusPillSection()
        Accordion("Reminders") {
            SwitchRow("Daily reminder notifications", st.notificationsEnabled, { on -> update { it.copy(notificationsEnabled = on) } }, icon = AstraIcons.Bell, divider = false)
            NotConnected("Reminder scheduling and the notification permission prompt connect in Phase 3; settings are saved.")
            SwitchRow("Sound", st.reminderSound, { on -> update { it.copy(reminderSound = on) } })
            SwitchRow("Vibration", st.reminderVibration, { on -> update { it.copy(reminderVibration = on) } }, icon = AstraIcons.Vibration)
            SettingsRow("Reminder frequency", icon = AstraIcons.Clock) {
                SelectField(st.reminderFrequency, ReminderFrequencies.map { Option(it, FrequencyLabels.getValue(it)) },
                    { f -> update { it.copy(reminderFrequency = f) } }, "Reminder frequency", enabled = st.notificationsEnabled)
            }
            SettingsRow("Send a test reminder") { AstraButton("Send test", {}, size = BtnSize.Small, enabled = false) }
            NotConnected("Test reminders need the native notification channel (Phase 3).")
        }
        Accordion("Daily refresh") {
            SettingsRow("Roll over to the next day at", divider = false) {
                SelectField(st.dailyResetHour, (0..23).map { Option(it, hourLabel(it)) }, { h -> update { it.copy(dailyResetHour = h) } }, "Daily refresh time")
            }
            Note("The app rolls over to the next day at this time instead of midnight. Existing records are never changed.")
        }
    }
}

/** `GritNotchRingSettings` (floating focus pill). */
@Composable
private fun FocusPillSection() {
    Lens {
        LensHead("Focus pill")
        SwitchRow("Show focus pill", false, {}, enabled = false, divider = false)
        Note("A thin green progress line floats over other apps during a timer. Drag it anywhere. Requires display over other apps permission.")
        NotConnected("The overlay service (NotchRingService) connects in Phase 3.")
    }
}

/** `GritShieldScreen`: header, `GritInlineBlockerSettings`, `GritAppLimits`. */
@Composable
fun ShieldScreen() {
    val c = astraColors(); val s by LocalStore.current.state.collectAsState()
    Column(Modifier.widthIn(max = 680.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(horizontal = 2.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(c.accentTint), contentAlignment = Alignment.Center) { AstraIconView(AstraIcons.Shield, c.accentDeep, 24.dp) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Eyebrow("Shield"); DisplayTitle("Protect your ", "attention.", size = 27f)
                Txt("Block distracting short-form content without blocking the entire app.", AstraType.body(c.muted, 13.sp, lineHeight = 1.45f))
            }
        }
        Lens {
            LensHead("Distraction blockers")
            SwitchRow("Block Instagram Reels", false, {}, enabled = false, divider = false)
            SwitchRow("Block YouTube Shorts", false, {}, enabled = false)
            Note("Enable Astra Distraction Blocker in Accessibility if prompted. Turning a blocker off stops blocking immediately.")
            NotConnected("The existing DistractionBlocker accessibility service connects in Phase 3.")
        }
        Lens {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt("Daily app limits", AstraType.serif(20.sp, c.ink, 560))
                        Txt("Give each app its own daily time budget.", AstraType.body(c.muted, 11.sp), Modifier.padding(top = 5.dp))
                    }
                    Txt("0 apps", AstraType.body(c.muted, 12.sp))
                }
                Txt("No limits yet. Choose an app to start.", AstraType.body(c.muted, 13.sp))
                AstraButton("+ Add app limit", {}, Modifier.fillMaxWidth(), BtnKind.Primary, enabled = false)
                Txt("Resets daily at ${s.settings.dailyResetHour.toString().padStart(2, '0')}:00 · Usage stays on your device.", AstraType.body(c.muted, 11.sp))
            }
            NotConnected("Per-app limits (AppLimitsPlugin, usage access) connect in Phase 3.")
        }
    }
}

/** `Xa` onboarding: name, tagline, continue. */
@Composable
fun WelcomeScreen(onDone: (String) -> Unit) {
    val prefs = LocalPrefsStore.current; val c = astraColors(); val haptics = LocalHaptics.current
    var name by rememberSaveable { mutableStateOf(prefs.userName) }
    val ready = name.isNotBlank()
    fun submit() { val n = capitalizeName(name); if (n.isNotEmpty()) { prefs.userName = n; onDone(n) } }
    Box(Modifier.fillMaxSize().background(c.fieldA).padding(20.dp), contentAlignment = Alignment.Center) {
        Lens(Modifier.widthIn(max = 560.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 25.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BasicTextField(name, { if (it.length <= 40) name = it },
                    Modifier.fillMaxWidth().semantics { contentDescription = "Your name" }.onFocusChanged { if (!it.isFocused && name.isNotEmpty()) name = capitalizeName(name) },
                    singleLine = true, textStyle = AstraType.display(38.sp, c.ink).copy(textAlign = TextAlign.Center), cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { submit() }),
                    decorationBox = { inner -> Box(contentAlignment = Alignment.Center) {
                        if (name.isEmpty()) Txt("Your name", AstraType.display(38.sp, c.faint), align = TextAlign.Center); inner() } })
                Txt("Astra — Build Through Action.", AstraType.accent(20.sp, c.accentDeep), align = TextAlign.Center)
                IconCircleButton(AstraIcons.ArrowRight, "Continue", { haptics?.tap(); submit() }, Modifier.padding(top = 14.dp), size = 48.dp,
                    tint = c.ctaText, background = Brush.linearGradient(listOf(c.ctaTop, c.ctaBottom)), enabled = ready)
            }
        }
    }
}

