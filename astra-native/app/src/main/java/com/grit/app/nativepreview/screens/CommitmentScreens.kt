@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.grit.app.nativepreview.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grit.app.nativepreview.data.*
import com.grit.app.nativepreview.ui.*
import kotlinx.coroutines.launch
import java.time.LocalDate

// ============================================================ Commitments (`ho` / `go`)

@Composable
fun CommitmentsScreen() {
    val store = LocalStore.current; val c = astraColors(); val scope = rememberCoroutineScope()
    val s by store.state.collectAsState()
    var confirming by remember { mutableStateOf<String?>(null) }
    val today = todayKey(s.settings.dailyResetHour)
    val rows = remember(s.commitments, s.dayRecords, s.settings.dailyResetHour) {
        s.commitments.map { Triple(it, summarize(s.recordsFor(it.id), s.settings.dailyResetHour), it.endDate >= today) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Eyebrow("Registry")
            DisplayTitle("Every ", "promise", " you keep", size = 30f, italicAccent = false)
        }
        CommitmentSection("Active", rows.filter { it.third }, "No active commitments.", false, confirming, { confirming = it }) { id ->
            scope.launch { store.deleteCommitment(id); confirming = null } }
        CommitmentSection("Completed", rows.filterNot { it.third }, "No completed commitments yet.", true, confirming, { confirming = it }) { id ->
            scope.launch { store.deleteCommitment(id); confirming = null } }
    }
}

@Composable
private fun CommitmentSection(title: String, rows: List<Triple<Commitment, Summary, Boolean>>, empty: String, complete: Boolean,
                              confirming: String?, onRequest: (String?) -> Unit, onDelete: (String) -> Unit) {
    val c = astraColors(); val nav = LocalNav.current
    Column {
        GroupHead(title, rows.size)
        if (rows.isEmpty()) Lens { Txt(empty, AstraType.body(c.muted, 13.sp), Modifier.padding(20.dp)) }
        else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { (cm, sum) -> androidx.compose.runtime.key(cm.id) {
                if (confirming == cm.id) InlineConfirm({
                    Txt(buildAnnotatedString { append("Delete "); withStyle(androidx.compose.ui.text.SpanStyle(color = c.ink, fontWeight = FontWeight.Bold)) { append(cm.name) }
                        append(" and all its history? This cannot be undone.") }.text, AstraType.body(c.danger, 13.sp))
                }, "Delete permanently", { onDelete(cm.id) }, { onRequest(null) })
                else Lens {
                    Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).pressable(label = cm.name) { nav.go(Routes.detail(cm.id)) }.padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Txt(cm.name, AstraType.serif(19.sp, c.ink, 500, 1.12f), maxLines = 2)
                                Txt("${targetLabel(cm)} · ${cm.durationDays} days · ${formatShortDate(cm.startDate)} – ${formatShortDate(cm.endDate)}",
                                    AstraType.body(c.muted, 12.sp, lineHeight = 1.4f))
                                ProgressTrack(sum.completionPercent / 100f, if (sum.completionPercent == 100) listOf(c.positive, c.accentBright)
                                    else listOf(c.accentDeep, c.accent, c.accentBright), height = 9.dp)
                            }
                            Column(Modifier.width(56.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                AnimatedNumber(sum.completionPercent, AstraType.body(if (complete) c.positive else c.accentDeep, 24.sp, FontWeight.Bold, 1f), suffix = "%")
                                Label("${sum.completedDays} / ${sum.totalPlanned} days", color = c.faint, size = 9f)
                            }
                        }
                        IconCircleButton(AstraIcons.Trash, "Delete ${cm.name}", { onRequest(cm.id) }, size = 38.dp, iconSize = 15.dp, tint = c.faint)
                    }
                }
            } }
        }
    }
}

// ============================================================ New commitment (`_o`)

@Composable
fun NewCommitmentScreen() {
    val store = LocalStore.current; val nav = LocalNav.current; val feedback = LocalFeedback.current; val c = astraColors()
    val scope = rememberCoroutineScope(); val context = LocalContext.current
    val s by store.state.collectAsState()
    var type by rememberSaveable { mutableStateOf(TrackingType.DURATION) }
    var name by rememberSaveable { mutableStateOf("") }
    var hours by rememberSaveable { mutableStateOf("1") }
    var minutes by rememberSaveable { mutableStateOf("0") }
    var duration by rememberSaveable { mutableStateOf("30") }
    var start by rememberSaveable { mutableStateOf(todayKey(s.settings.dailyResetHour)) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var saving by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }
    val completion = type == TrackingType.COMPLETION
    val dur = duration.toIntOrNull() ?: 0
    val end = if (start.isNotEmpty() && dur > 0) endDateFor(start, dur) else null

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Eyebrow("Define"); DisplayTitle("A new ", "commitment", size = 30f, italicAccent = false)
            Txt("A promise, measured in days and minutes.", AstraType.body(c.muted, 14.sp))
        }
        Lens {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Field("Commitment Name", errors["name"]) {
                    InputBox(name, { name = it }, "e.g. Study Electronics", "Commitment Name", errors["name"] != null)
                }
                Field("Tracking Type", null) {
                    Row(Modifier.clip(RoundedCornerShape(50)).background(c.surfaceSunk).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        listOf(TrackingType.DURATION to "Duration", TrackingType.COMPLETION to "Completion").forEach { (t, l) ->
                            val on = type == t
                            Txt(l.uppercase(), AstraType.body(if (on) c.accentDeep else c.muted, 11.sp, FontWeight.Bold, 1.2f).copy(letterSpacing = androidx.compose.ui.unit.TextUnit(.06f, androidx.compose.ui.unit.TextUnitType.Em)),
                                Modifier.clip(RoundedCornerShape(50)).background(if (on) c.surfaceStrong else Color.Transparent)
                                    .pressable(role = Role.RadioButton, label = l) { type = t }.padding(horizontal = 16.dp, vertical = 10.dp))
                        }
                    }
                }
                if (completion) Txt(buildAnnotatedString { append("No timer — just a simple ")
                    withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)) { append("Complete") }; append(" tap once per day.") }.text,
                    AstraType.body(c.muted, 13.sp))
                else Field("Daily Target", errors["hours"] ?: errors["minutes"]) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WheelField(hours, (0..12).map { Option(it.toString(), "$it hr") }, { hours = it }, "Hours", Modifier.weight(1f))
                        WheelField(minutes, (0..55 step 5).map { Option(it.toString(), "$it min") }, { minutes = it }, "Minutes", Modifier.weight(1f))
                    }
                }
                Field("Duration (days)", errors["duration"]) {
                    InputBox(duration, { v -> duration = v.filter { it.isDigit() } }, "", "Duration (days)", errors["duration"] != null, KeyboardType.Number)
                }
                Field("Start Date", errors["startDate"]) {
                    // Native date input: the platform date picker, as the WebView's <input type=date> opened.
                    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(AstraDimens.radiusMd)).background(c.surfaceStrong)
                        .border(1.dp, c.surfaceSunk, RoundedCornerShape(AstraDimens.radiusMd))
                        .pressable(label = "Start Date") {
                            val d = runCatching { LocalDate.parse(start) }.getOrDefault(LocalDate.now())
                            DatePickerDialog(context, { _, y, m, day -> start = LocalDate.of(y, m + 1, day).toString() }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                        }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Txt(if (start.isEmpty()) "" else formatLongDate(start), AstraType.body(c.ink, 14.sp))
                    }
                }
                if (end != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(AstraDimens.radiusMd)).background(c.accentWash).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Eyebrow("Scheduled")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
                        Txt(formatLongDate(start), AstraType.body(c.ink, 13.sp)); AstraIconView(AstraIcons.ArrowRight, c.accentDeep, 15.dp)
                        Txt(formatLongDate(end), AstraType.body(c.ink, 13.sp))
                    }
                }
                submitError?.let { Txt(it, AstraType.body(c.danger, 11.sp, FontWeight.SemiBold)) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AstraButton("Cancel", { nav.back() }, Modifier.weight(1f))
                    AstraButton(if (saving) "Creating…" else "Start Commitment", {
                        val e = validateNewCommitment(name, type, hours, minutes, duration, start); errors = e
                        if (e.isEmpty() && !saving) { saving = true; submitError = null
                            scope.launch {
                                runCatching {
                                    val secs = if (completion) 0L else ((hours.toLongOrNull() ?: 0) * 3600 + (minutes.toLongOrNull() ?: 0) * 60)
                                    store.createCommitment(NewCommitment(name.trim(), secs, dur, start, type))
                                }.onSuccess { nav.replace(Routes.detail(it.id)); feedback.toast("Commitment created") }
                                    .onFailure { submitError = it.message ?: "Could not create the commitment." }
                                saving = false
                            }
                        }
                    }, Modifier.weight(1f), BtnKind.Primary, enabled = !saving)
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, error: String?, content: @Composable () -> Unit) {
    val c = astraColors()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(label); content(); if (error != null) Txt(error, AstraType.body(c.danger, 11.sp, FontWeight.SemiBold))
    }
}

@Composable
internal fun InputBox(value: String, onChange: (String) -> Unit, placeholder: String, label: String, invalid: Boolean,
                      keyboard: KeyboardType = KeyboardType.Text) {
    val c = astraColors(); val shape = RoundedCornerShape(AstraDimens.radiusMd)
    BasicTextField(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label }, singleLine = true,
        textStyle = AstraType.body(c.ink, 14.sp), cursorBrush = SolidColor(c.accent), keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(shape).background(c.surfaceStrong)
                .border(1.dp, if (invalid) c.danger.copy(alpha = .6f) else c.surfaceSunk, shape).padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) Txt(placeholder, AstraType.body(c.faint, 14.sp))
                inner()
            }
        })
}

// ============================================================ Commitment detail (`xo`)

@Composable
fun CommitmentDetailScreen(id: String) {
    val store = LocalStore.current; val nav = LocalNav.current; val c = astraColors(); val scope = rememberCoroutineScope()
    val s by store.state.collectAsState()
    var selected by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val cm = s.commitments.firstOrNull { it.id == id }
    if (cm == null) {
        Lens { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Txt("This commitment could not be found.", AstraType.body(c.ink, 14.sp))
            AstraButton("Back to Commitments", { nav.go(Routes.Commitments) }, kind = BtnKind.Primary)
        } }
        return
    }
    val records = remember(s.dayRecords, id) { s.recordsFor(id) }
    val sum = remember(records, s.settings.dailyResetHour) { summarize(records, s.settings.dailyResetHour) }
    val weeks = remember(records) { calendarWeeks(records) }
    val sel = selected?.let { d -> records.firstOrNull { it.date == d } }
    val isCompletion = cm.trackingType == TrackingType.COMPLETION
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.pressable(label = "Commitments") { nav.go(Routes.Commitments) }.padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            AstraIconView(AstraIcons.ArrowLeft, c.accentDeep, 13.dp); Txt("Commitments", AstraType.body(c.accentDeep, 13.sp, FontWeight.SemiBold))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow("Commitment"); Txt(cm.name, AstraType.display(28.sp, c.ink))
                Txt("${targetLabel(cm)} · ${cm.durationDays} days · ${formatShortDate(cm.startDate)} – ${formatShortDate(cm.endDate)}", AstraType.body(c.muted, 13.sp))
            }
            FocusLens(sum.completionPercent.toDouble(), 96.dp, state = if (sum.completionPercent == 100) LensState.Done else LensState.Idle) {
                Txt("${sum.completionPercent}%", AstraType.serif(22.sp, c.ocean950(), 500))
            }
        }
        BoxWithConstraints {
            val wide = maxWidth >= 720.dp
            val calendar: @Composable (Modifier) -> Unit = { m -> Lens(m) {
                LensHead("History", trailing = "${sum.completedDays} / ${sum.totalPlanned} days")
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("S", "M", "T", "W", "T", "F", "S").forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Label(it, color = c.faint) } }
                    }
                    weeks.forEach { week -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        week.forEach { r -> Box(Modifier.weight(1f).aspectRatio(1f)) { if (r != null) CalendarDay(r, s.timer, s.settings.dailyResetHour, r.date == selected) { selected = r.date } } }
                    } }
                }
                FlowRow(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(c.faint to "Not started", c.warning to "Partial", c.danger to "Missed", c.positive to "Done").forEach { (col, l) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(col)); Txt(l, AstraType.body(c.muted, 11.sp))
                        }
                    }
                }
            } }
            val dayCard: @Composable (Modifier) -> Unit = { m -> Lens(m) {
                LensHead("Day detail")
                Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (sel == null) Txt("Select a droplet in the history to read its record.", AstraType.body(c.muted, 13.sp))
                    else {
                        val st = dayStatus(sel, s.timer, s.settings.dailyResetHour)
                        Txt(formatLongDate(sel.date), AstraType.serif(18.sp, c.ink)); StatusPill(st)
                        if (!isCompletion) { DetailRow("Target", formatDuration(sel.targetSeconds.toDouble())); DetailRow("Recorded", formatClock(sel.elapsedSeconds)) }
                        sel.completedAt?.let { DetailRow("Completed", dateKeyOf(it)) }
                        if (st == DayStatus.COMPLETED_LATE) Txt("Originally scheduled for ${formatShortDate(sel.date)}. This day was not completed on time and cannot be marked as completed on schedule.",
                            AstraType.body(c.muted, 12.sp))
                    }
                }
            } }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { calendar(Modifier.weight(1.3f)); dayCard(Modifier.weight(1f)) }
            else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { calendar(Modifier); dayCard(Modifier) }
        }
        if (confirmDelete) InlineConfirm({ Txt("Delete this commitment and all its history? This cannot be undone.", AstraType.body(c.danger, 13.sp)) },
            "Delete permanently", { scope.launch { store.deleteCommitment(cm.id); nav.go(Routes.Commitments) } }, { confirmDelete = false })
        else AstraButton("Delete commitment", { confirmDelete = true }, kind = BtnKind.Danger)
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    val c = astraColors()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label); Txt(value, AstraType.body(c.ink, 13.sp, FontWeight.Medium))
    }
}

/** `.commitment-calendar-day.cal-*` droplet. */
@Composable
private fun CalendarDay(r: DayRecord, timer: TimerState?, reset: Int, selected: Boolean, onClick: () -> Unit) {
    val c = astraColors(); val st = dayStatus(r, timer, reset)
    val shape = RoundedCornerShape(30)
    val (bg: Brush, fg: Color) = when (st) {
        DayStatus.IN_PROGRESS -> Brush.linearGradient(listOf(c.accentBright, c.accent)) to Color.White
        DayStatus.PARTIAL -> Brush.radialGradient(listOf(Color(0xFFF3D199), c.warning)) to Color(0xFF6B4A1F)
        DayStatus.MISSED -> Brush.radialGradient(listOf(Color(0xFFEAA08D), c.danger)) to Color.White
        DayStatus.DONE -> Brush.radialGradient(listOf(c.accentBright, c.positive)) to Color.White
        DayStatus.COMPLETED_LATE -> SolidColor(c.surface2) to c.positive
        DayStatus.NOT_STARTED -> SolidColor(c.surface2) to c.muted
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).scale(if (selected) 1.08f else 1f).clip(shape).background(bg)
        .then(if (st == DayStatus.COMPLETED_LATE) Modifier.border(2.dp, c.positive, shape) else if (selected) Modifier.border(3.dp, c.accent.copy(alpha = .35f), shape) else Modifier)
        .pressable(label = "${formatLongDate(r.date)}: ${st.name}", onClick = onClick), contentAlignment = Alignment.Center) {
        Txt(dayOfMonth(r.date).toString(), AstraType.body(fg, 12.sp, FontWeight.SemiBold, 1.1f))
    }
}
