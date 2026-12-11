package com.grit.app.nativepreview.data

import androidx.compose.runtime.Immutable

/*
 * Data model of the installed app's IndexedDB `the-architect` v1 stores
 * (commitments, dayRecords, timerState, settings). Field names and string values are kept
 * identical so the Phase 4 migration can copy records without transformation.
 */

enum class TrackingType { DURATION, COMPLETION }

/** Stored dayRecord.status. */
enum class RecordStatus { NOT_STARTED, PARTIAL, DONE }

/** Derived day status (`ri`) with the app's display labels (`ii`). */
enum class DayStatus(val label: String) {
    NOT_STARTED("NOT STARTED"), IN_PROGRESS("IN PROGRESS"), PARTIAL("PARTIAL"),
    DONE("DONE"), COMPLETED_LATE("COMPLETED LATE"), MISSED("MISSED"),
}

@Immutable
data class Commitment(
    val id: String,
    val name: String,
    val dailyTargetSeconds: Long,
    val durationDays: Int,
    val trackingType: TrackingType,
    val startDate: String,      // yyyy-MM-dd (local)
    val endDate: String,
    val createdAt: Long,
)

@Immutable
data class DayRecord(
    val id: String,             // `${commitmentId}_${date}`
    val commitmentId: String,
    val date: String,
    val targetSeconds: Long,
    val elapsedSeconds: Double,
    val status: RecordStatus,
    val completedAt: Long? = null,
)

enum class TimerStatus { running, paused }

@Immutable
data class TimerState(
    val commitmentId: String,
    val dayDate: String,
    val status: TimerStatus,
    val baselineSeconds: Double,
    val accumulatedSeconds: Double,
    val runStartedAt: Long?,
) { val id: String get() = "current" }

val ReminderFrequencies = listOf("EVERY_1H", "EVERY_2H", "EVERY_3H", "EVERY_4H", "EVERY_5H")

@Immutable
data class AppSettings(
    val theme: String = "light",
    val notificationsEnabled: Boolean = false,
    val hasOnboarded: Boolean = false,
    val reminderSound: Boolean = true,
    val reminderVibration: Boolean = true,
    val reminderFrequency: String = "EVERY_1H",
    val dailyResetHour: Int = 0,
) {
    /** `wi`: unknown frequencies fall back to the default. */
    fun normalized() = if (reminderFrequency in ReminderFrequencies) this else copy(reminderFrequency = "EVERY_1H")
}

/** New-commitment input (`createCommitment` argument). */
data class NewCommitment(
    val name: String,
    val dailyTargetSeconds: Long,
    val durationDays: Int,
    val startDate: String,
    val trackingType: TrackingType,
)

/** `oi` result: one Today row. */
@Immutable
data class TodayItem(
    val commitment: Commitment,
    val trackingType: TrackingType,
    val record: DayRecord,
    val status: DayStatus,
    val liveElapsed: Double,
    val remaining: Double,
    val percent: Double,
    val isTimedHere: Boolean,
)

/** `ni` result. */
@Immutable
data class Summary(
    val totalPlanned: Int,
    val completedDays: Int,
    val partialDays: Int,
    val missedDays: Int,
    val notStartedFuture: Int,
    val completionPercent: Int,
    val consistencyPercent: Int,
)
