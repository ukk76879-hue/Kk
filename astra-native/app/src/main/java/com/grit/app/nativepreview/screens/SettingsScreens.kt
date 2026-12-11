package com.grit.app.nativepreview.screens

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.grit.app.nativepreview.data.ReminderFrequencies
import com.grit.app.nativepreview.data.capitalizeName
import com.grit.app.nativepreview.data.hourLabel
import com.grit.app.nativepreview.platform.AppLimitsController
import com.grit.app.nativepreview.platform.Blockers
import com.grit.app.nativepreview.platform.NotchRing
import com.grit.app.nativepreview.platform.Reminders
import com.grit.app.nativepreview.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Static option lists hoisted out of composition (stable instances → selects skip recomposition).
private val LayoutOptions = listOf(Option("compact", "Compact"), Option("standard", "Standard"), Option("detailed", "Detailed"))
private val PeriodOptions = listOf(Option(7, "7 days"), Option(14, "14 days"), Option(30, "30 days"))
private val HeightOptions = listOf(Option("auto", "Auto"), Option("small", "Small"), Option("medium", "Medium"), Option("large", "Large"))
private val HourOptions = (0..23).map { Option(it, hourLabel(it)) }
private val LimitHourOptions = (0..24).map { Option(it, it.toString()) }
private val LimitMinuteOptions = (0..59).map { Option(it, it.toString()) }
private val FrequencyLabels = mapOf("EVERY_1H" to "Every 1 hour", "EVERY_2H" to "Every 2 hours", "EVERY_3H" to "Every 3 hours",
    "EVERY_4H" to "Every 4 hours", "EVERY_5H" to "Every 5 hours")
private val FrequencyOptions = ReminderFrequencies.map { Option(it, FrequencyLabels.getValue(it)) }

/** `No` Settings screen. */
@Composable
fun SettingsScreen() {
    val store = LocalStore.current; val prefs = LocalPrefsStore.current; val c = astraColors(); val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val s by store.state.collectAsStateWithLifecycle(); val ap by prefs.appearance.collectAsStateWithLifecycle(); val gp by prefs.progress.collectAsStateWithLifecycle()
    val st = s.settings
    fun update(f: (com.grit.app.nativepreview.data.AppSettings) -> com.grit.app.nativepreview.data.AppSettings) = scope.launch { store.updateSettings(f) }

    // Notification permission (`Gi` on mount, `Ki` when enabling).
    var permission by remember { mutableStateOf(Reminders.Permission.default) }
    var testSent by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { scope.launch { permission = Reminders.permission(context, prefs) }; onPauseOrDispose {} }
    val requester = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        scope.launch {
            prefs.setNotificationsRequested(); permission = Reminders.permission(context, prefs)
            if (ok && permission == Reminders.Permission.granted) store.updateSettings { it.copy(notificationsEnabled = true) }
        }
    }
    fun setNotifications(on: Boolean) {
        if (on && permission != Reminders.Permission.granted) {
            if (Build.VERSION.SDK_INT >= 33) requester.launch(Manifest.permission.POST_NOTIFICATIONS)
            else scope.launch { permission = Reminders.permission(context, prefs); if (permission == Reminders.Permission.granted) store.updateSettings { it.copy(notificationsEnabled = true) } }
            return
        }
        update { it.copy(notificationsEnabled = on) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Txt("Settings", AstraType.display(30.sp, c.ink), Modifier.padding(top = 8.dp, bottom = 4.dp))
        Accordion("Appearance") {
            SwitchRow("Dark theme", st.theme == "dark", { on -> update { it.copy(theme = if (on) "dark" else "light") } }, divider = false)
            SwitchRow("Fluid animations", ap.motion, { prefs.setAppearance(ap.copy(motion = it)) })
            SwitchRow("Haptic feedback", ap.haptics, { prefs.setAppearance(ap.copy(haptics = it)) })
            SwitchRow("Celebration effects", ap.celebration, { prefs.setAppearance(ap.copy(celebration = it)) })
            SettingsRow("Progress layout") { SelectField(gp.layout, LayoutOptions,
                { prefs.setProgress(gp.copy(layout = it)) }, "Progress layout") }
            SettingsRow("Graph period") { SelectField(gp.period, PeriodOptions,
                { prefs.setProgress(gp.copy(period = it)) }, "Graph period") }
            SwitchRow("Show activity graph", gp.graph, { prefs.setProgress(gp.copy(graph = it)) })
            SettingsRow("Graph height") { SelectField(gp.height, HeightOptions,
                { prefs.setProgress(gp.copy(height = it)) }, "Graph height") }
        }
        FocusPillSection()
        Accordion("Reminders") {
            SwitchRow("Daily reminder notifications", st.notificationsEnabled, ::setNotifications, icon = AstraIcons.Bell, divider = false)
            if (permission == Reminders.Permission.denied)
                Note("Notifications are blocked at the browser/system level. Allow them for Astra in your device settings to enable reminders.", warning = true)
            SwitchRow("Sound", st.reminderSound, { on -> update { it.copy(reminderSound = on) } })
            SwitchRow("Vibration", st.reminderVibration, { on -> update { it.copy(reminderVibration = on) } }, icon = AstraIcons.Vibration)
            SettingsRow("Reminder frequency", icon = AstraIcons.Clock) {
                SelectField(st.reminderFrequency, FrequencyOptions,
                    { f -> update { it.copy(reminderFrequency = f) } }, "Reminder frequency", enabled = st.notificationsEnabled)
            }
            SettingsRow("Send a test reminder") {
                AstraButton("Send test", { Reminders.sendTest(context, st.reminderVibration); testSent = true }, size = BtnSize.Small,
                    enabled = st.notificationsEnabled && permission == Reminders.Permission.granted)
            }
            if (testSent) Note("Test reminder sent.")
        }
        Accordion("Daily refresh") {
            SettingsRow("Roll over to the next day at", divider = false) {
                SelectField(st.dailyResetHour, HourOptions, { h -> update { it.copy(dailyResetHour = h) } }, "Daily refresh time")
            }
            Note("The app rolls over to the next day at this time instead of midnight. Existing records are never changed.")
        }
    }
}

/** `GritNotchRingSettings` (floating focus pill). */
@Composable
private fun FocusPillSection() {
    val context = LocalContext.current; val store = LocalStore.current; val c = astraColors()
    var state by remember { mutableStateOf<NotchRing.State?>(null) }
    var error by remember { mutableStateOf("") }
    LifecycleResumeEffect(Unit) { state = runCatching { NotchRing.state(context) }.getOrElse { error = "Ring unavailable on this build."; null }; onPauseOrDispose {} }
    fun toggle(on: Boolean) {
        try { error = ""; state = NotchRing.setEnabled(context as Activity, on); store.onResume() } catch (_: Exception) { error = "Could not change ring setting." }
    }
    Lens {
        LensHead("Focus pill")
        SwitchRow("Show focus pill", state?.enabled == true, ::toggle, enabled = state != null, divider = false)
        Note("A thin green progress line floats over other apps during a timer. Drag it anywhere. Requires display over other apps permission.")
        if (state?.enabled == true && state?.permission == false) AstraButton("Grant overlay permission", { toggle(true) }, Modifier.padding(start = 16.dp, bottom = 12.dp))
        if (error.isNotEmpty()) Txt(error, AstraType.body(c.danger, 12.sp), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
    }
}

/** `GritShieldScreen`: header, `GritInlineBlockerSettings`, `GritAppLimits`. */
@Composable
fun ShieldScreen() {
    val c = astraColors()
    Column(Modifier.widthIn(max = 680.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(horizontal = 2.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(c.accentTint), contentAlignment = Alignment.Center) { AstraIconView(AstraIcons.Shield, c.accentDeep, 24.dp) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Eyebrow("Shield"); DisplayTitle("Protect your ", "attention.", size = 27f)
                Txt("Block distracting short-form content without blocking the entire app.", AstraType.body(c.muted, 13.sp, lineHeight = 1.45f))
            }
        }
        BlockerSection()
        AppLimitsSection()
    }
}

/** `GritInlineBlockerSettings` */
@Composable
private fun BlockerSection() {
    val context = LocalContext.current
    var state by remember { mutableStateOf<Blockers.State?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var service by remember { mutableStateOf(true to true) }   // accessibility enabled, service connected
    // Re-read on every resume: the user may have changed Accessibility settings meanwhile.
    LifecycleResumeEffect(Unit) {
        runCatching { Blockers.read(context) }.onSuccess { state = it }.onFailure { error = "Blocker controls are unavailable. Reopen Settings to retry." }
        service = Blockers.serviceEnabled(context) to com.grit.app.AppLimits.connected()
        onPauseOrDispose {}
    }
    fun toggle(instagram: Boolean, enabled: Boolean) {
        if (busy || state == null) return
        busy = true; error = ""
        try {
            Blockers.setEnabled(context, instagram, enabled)
            val next = Blockers.read(context); state = next
            if ((if (instagram) next.instagram else next.youtube) != enabled) error = "Could not change the blocker setting."
            else if (enabled) try { Blockers.openSettingsIfNeeded(context) } catch (_: Exception) { error = "Open Android Settings > Accessibility to enable Astra Distraction Blocker." }
        } catch (_: Exception) { error = "Could not save the setting. Reopen Settings to retry." } finally { busy = false }
    }
    Lens {
        LensHead("Distraction blockers")
        SwitchRow("Block Instagram Reels", state?.instagram == true, { toggle(true, it) }, enabled = state != null && !busy, divider = false)
        SwitchRow("Block YouTube Shorts", state?.youtube == true, { toggle(false, it) }, enabled = state != null && !busy)
        val (enabled, connected) = service
        if (!enabled && (state?.instagram == true || state?.youtube == true))
            Note("Not blocking: Astra Distraction Blocker is off in Accessibility settings.", warning = true)
        else if (enabled && !connected) Note("Astra Distraction Blocker is on but not running. Turn it off and on again in Accessibility settings.", warning = true)
        if (!enabled) AstraButton("Open accessibility settings", { runCatching { Blockers.openSettingsIfNeeded(context) } },
            Modifier.padding(start = 16.dp, bottom = 12.dp), size = BtnSize.Small)
        Note("Enable Astra Distraction Blocker in Accessibility if prompted. Turning a blocker off stops blocking immediately.")
        if (error.isNotEmpty()) Note(error, warning = true)
    }
}

private fun clock(t: Long): String = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(t))

private fun fmt(s: Long?): String { if (s == null) return "—"; val v = maxOf(s, 0); val h = v / 3600; return "${if (h > 0) "${h}h " else ""}${v % 3600 / 60}m" }

/** `GritAppLimits` */
@Composable
private fun AppLimitsSection() {
    val context = LocalContext.current; val c = astraColors(); val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<AppLimitsController.State?>(null) }
    var apps by remember { mutableStateOf<List<AppLimitsController.App>?>(null) }
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }   // package, name, enabled
    var hours by remember { mutableIntStateOf(0) }; var minutes by remember { mutableIntStateOf(30) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<AppLimitsController.Limit?>(null) }
    suspend fun refresh() { runCatching { AppLimitsController.state(context) }.onSuccess { state = it }.onFailure { error = "App limits native integration is unavailable." } }
    // Refresh on resume and every 5 s while visible.
    LifecycleResumeEffect(Unit) { val job = scope.launch { while (true) { refresh(); delay(5000) } }; onPauseOrDispose { job.cancel() } }
    fun action(block: suspend () -> Unit) = scope.launch {
        busy = true; error = ""
        try { block(); refresh() } catch (e: Exception) { error = e.message ?: "Could not save app limit." } finally { busy = false }
    }
    fun edit(pkg: String, name: String, mins: Int?, enabled: Boolean) {
        val m = mins ?: 30; editing = Triple(pkg, name, enabled); hours = m / 60; minutes = m % 60; apps = null
    }
    val rows = state?.limits ?: emptyList()
    Lens {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt("Daily app limits", AstraType.serif(20.sp, c.ink, 560))
                    Txt("Give each app its own daily time budget.", AstraType.body(c.muted, 11.sp), Modifier.padding(top = 5.dp))
                }
                Txt("${rows.size} apps", AstraType.body(c.muted, 12.sp))
            }
            val st = state
            if (st == null) Txt(error.ifEmpty { "Loading app limits…" }, AstraType.body(c.muted, 13.sp))
            if (st != null && !st.usageAccess) PermissionCard("Usage access required", "Allows Astra to measure foreground app usage.", "Grant usage access", busy) {
                action { AppLimitsController.openPermission(context, usage = true) } }
            if (st != null && !st.accessibility) PermissionCard("Enable Astra Distraction Blocker", "Uses the same accessibility service as Reels and Shorts blocking.",
                "Open accessibility settings", busy) { action { AppLimitsController.openPermission(context, usage = false) } }
            if (st != null && st.accessibility && !st.serviceConnected) Txt("Astra Distraction Blocker is on but not running, so limits are not enforced. Turn it off and on again in Accessibility settings.",
                AstraType.body(c.warning, 11.sp))
            if (st != null && st.usageAccess && !st.usageAvailable) Txt("Usage history is temporarily unavailable. Enforcement is not guaranteed.", AstraType.body(c.muted, 11.sp))
            rows.forEach { a -> androidx.compose.runtime.key(a.packageName) {
                val total = a.minutes * 60L; val known = a.usedSeconds != null; val used = a.usedSeconds ?: 0L
                val pct = if (known && total > 0) minOf(100.0, used * 100.0 / total) else 0.0
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.accentTint).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(c.accentDeep), contentAlignment = Alignment.Center) {
                            Txt(a.name.take(1).uppercase(), AstraType.body(if (c.dark) Color(0xFF17131E) else Color.White, 15.sp, FontWeight.SemiBold, 1.1f))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Txt(a.name, AstraType.body(c.ink, 14.sp, FontWeight.SemiBold, 1.3f))
                            Txt("${if (known) fmt(used) + " used" else "Usage unavailable"} · ${fmt(total)} limit", AstraType.body(c.muted, 12.sp))
                        }
                        AstraSwitch(a.enabled, { on -> action { AppLimitsController.save(context, a.packageName, a.minutes, on) } }, "Enable limit for ${a.name}", !busy && a.eligible)
                    }
                    ProgressTrack((pct / 100).toFloat(), if (pct >= 100) listOf(Color(0xFFBC665F), Color(0xFFBC665F)) else listOf(c.accent, c.accent), height = 7.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val caption = when { !a.eligible -> "App unavailable"; !a.enabled -> "Limit disabled"; !known -> "Usage access required"
                            a.blockedUntil != null || pct >= 100 -> if (st?.serviceConnected != true) "Limit reached · blocker service not running"
                                else "Time's up · unlocks at " + clock(a.blockedUntil ?: com.grit.app.AppLimits.nextReset(context, System.currentTimeMillis()))
                            else -> "${fmt(total - used)} remaining" }
                        Txt(caption, AstraType.body(c.muted, 12.sp), Modifier.weight(1f))
                        AstraButton("Edit", { edit(a.packageName, a.name, a.minutes, a.enabled) }, size = BtnSize.Small, enabled = !busy && a.eligible)
                        AstraButton("Remove", { removing = a }, size = BtnSize.Small, enabled = !busy)
                    }
                }
            } }
            if (st != null && rows.isEmpty()) Txt("No limits yet. Choose an app to start.", AstraType.body(c.muted, 13.sp))
            if (st != null) AstraButton("+ Add app limit", { action { apps = AppLimitsController.listApps(context); search = ""; editing = null } },
                Modifier.fillMaxWidth(), BtnKind.Primary, enabled = !busy)
            apps?.let { list ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.accentTint).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Txt("Choose an app", AstraType.body(c.ink, 14.sp, FontWeight.SemiBold)); AstraButton("Close", { apps = null }, size = BtnSize.Small, enabled = !busy)
                    }
                    InputBox(search, { search = it }, "Search installed apps", "Search installed apps", false)
                    val filtered = remember(list, rows, search) {
                        val q = search.lowercase(); val limited = rows.mapTo(HashSet()) { it.packageName }
                        list.filter { a -> a.packageName !in limited && a.name.lowercase().contains(q) }
                    }
                    // Installed apps can number in the hundreds: lazy, keyed by package.
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered, key = { it.packageName }, contentType = { 0 }) { a ->
                            Txt(a.name, AstraType.body(c.ink, 14.sp), Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(9.dp))
                                .pressable(enabled = !busy, label = a.name) { edit(a.packageName, a.name, null, true) }.padding(12.dp))
                        }
                    }
                }
            }
            editing?.let { (pkg, name, enabled) ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.accentTint).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Txt("Daily limit · $name", AstraType.body(c.ink, 14.sp, FontWeight.SemiBold))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) { Txt("Hours", AstraType.body(c.ink, 12.sp))
                            WheelField(hours, LimitHourOptions, { hours = it }, "Hours") }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) { Txt("Minutes", AstraType.body(c.ink, 12.sp))
                            WheelField(minutes, LimitMinuteOptions, { minutes = it }, "Minutes") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AstraButton("Cancel", { editing = null }, Modifier.weight(1f), enabled = !busy)
                        AstraButton("Save limit", {
                            val n = hours * 60 + minutes
                            if (minutes > 59 || n < 1 || n > 1440) error = "Choose a limit between 1 minute and 24 hours."
                            else action { AppLimitsController.save(context, pkg, n, enabled); editing = null }
                        }, Modifier.weight(1f), BtnKind.Primary, enabled = !busy)
                    }
                }
            }
            if (error.isNotEmpty() && st != null) Txt(error, AstraType.body(Color(0xFFB85D55), 13.sp))
            if (st != null) Txt("Resets daily at ${st.resetHour.toString().padStart(2, '0')}:00 · Usage stays on your device.", AstraType.body(c.muted, 11.sp))
        }
    }
    removing?.let { a ->
        // window.confirm(`Remove the limit for ${name}?`)
        AstraSheet({ removing = null }) {
            Txt("Remove the limit for ${a.name}?", AstraType.body(c.ink, 15.sp, FontWeight.Medium), Modifier.padding(bottom = 14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AstraButton("Cancel", { removing = null }, Modifier.weight(1f))
                AstraButton("Remove", { removing = null; action { AppLimitsController.remove(context, a.packageName) } }, Modifier.weight(1f), BtnKind.Danger)
            }
        }
    }
}

@Composable
private fun PermissionCard(title: String, body: String, button: String, busy: Boolean, onClick: () -> Unit) {
    val c = astraColors()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.accentTint).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Txt(title, AstraType.body(c.ink, 14.sp, FontWeight.Bold)); Txt(body, AstraType.body(c.muted, 13.sp)); AstraButton(button, onClick, size = BtnSize.Small, enabled = !busy)
    }
}

/** `Xa` onboarding: name, tagline, continue. */
@Composable
fun WelcomeScreen(onDone: (String) -> Unit) {
    val prefs = LocalPrefsStore.current; val c = astraColors(); val haptics = LocalHaptics.current
    var name by rememberSaveable { mutableStateOf(prefs.userName) }
    val ready = name.isNotBlank()
    fun submit() { val n = capitalizeName(name); if (n.isNotEmpty()) { prefs.userName = n; onDone(n) } }
    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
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

