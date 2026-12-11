package com.grit.app.nativepreview.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import com.grit.app.nativepreview.data.Commitment
import com.grit.app.nativepreview.data.DayRecord
import com.grit.app.nativepreview.data.RecordStatus
import com.grit.app.nativepreview.data.TimerState
import com.grit.app.nativepreview.data.TimerStatus
import com.grit.app.nativepreview.data.TrackingType

/*
 * Room mirror of the installed app's IndexedDB database `the-architect` v1: object stores
 * `commitments` (key id), `dayRecords` (key id, indexes commitmentId + date) and
 * `timerState` (key id = "current"). Column names equal the original record fields.
 */

@Entity(tableName = "commitments")
data class CommitmentEntity(
    @PrimaryKey val id: String, val name: String, val dailyTargetSeconds: Long, val durationDays: Int,
    val trackingType: String, val startDate: String, val endDate: String, val createdAt: Long,
) {
    fun toModel() = Commitment(id, name, dailyTargetSeconds, durationDays, runCatching { TrackingType.valueOf(trackingType) }.getOrDefault(TrackingType.DURATION),
        startDate, endDate, createdAt)
    companion object { fun of(c: Commitment) = CommitmentEntity(c.id, c.name, c.dailyTargetSeconds, c.durationDays, c.trackingType.name, c.startDate, c.endDate, c.createdAt) }
}

@Entity(tableName = "dayRecords", indices = [Index("commitmentId"), Index("date")])
data class DayRecordEntity(
    @PrimaryKey val id: String, val commitmentId: String, val date: String, val targetSeconds: Long,
    val elapsedSeconds: Double, val status: String, val completedAt: Long?,
) {
    fun toModel() = DayRecord(id, commitmentId, date, targetSeconds, elapsedSeconds, RecordStatus.valueOf(status), completedAt)
    companion object { fun of(r: DayRecord) = DayRecordEntity(r.id, r.commitmentId, r.date, r.targetSeconds, r.elapsedSeconds, r.status.name, r.completedAt) }
}

@Entity(tableName = "timerState")
data class TimerStateEntity(
    @PrimaryKey val id: String = "current", val commitmentId: String, val dayDate: String, val status: String,
    val baselineSeconds: Double, val accumulatedSeconds: Double, val runStartedAt: Long?,
) {
    fun toModel() = TimerState(commitmentId, dayDate, TimerStatus.valueOf(status), baselineSeconds, accumulatedSeconds, runStartedAt)
    companion object { fun of(t: TimerState) = TimerStateEntity("current", t.commitmentId, t.dayDate, t.status.name, t.baselineSeconds, t.accumulatedSeconds, t.runStartedAt) }
}

@Dao
interface ArchitectDao {
    @Query("SELECT * FROM commitments ORDER BY createdAt DESC") suspend fun commitments(): List<CommitmentEntity>
    @Query("SELECT * FROM dayRecords") suspend fun dayRecords(): List<DayRecordEntity>
    @Query("SELECT * FROM timerState WHERE id = 'current'") suspend fun timer(): TimerStateEntity?
    @Query("SELECT COUNT(*) FROM commitments") suspend fun commitmentCount(): Int
    @Query("SELECT COUNT(*) FROM dayRecords") suspend fun dayRecordCount(): Int

    @Upsert suspend fun upsertCommitment(c: CommitmentEntity)
    @Upsert suspend fun upsertRecords(r: List<DayRecordEntity>)
    @Upsert suspend fun upsertTimer(t: TimerStateEntity)
    @Query("DELETE FROM timerState WHERE id = 'current'") suspend fun clearTimer()
    @Query("DELETE FROM dayRecords WHERE commitmentId = :id") suspend fun deleteRecordsOf(id: String)
    @Query("DELETE FROM commitments WHERE id = :id") suspend fun deleteCommitment(id: String)

    /** `fi`: a commitment and all its scheduled day records, atomically. */
    @Transaction suspend fun insertCommitment(c: CommitmentEntity, records: List<DayRecordEntity>) { upsertCommitment(c); upsertRecords(records) }
    /** `pi` (+ timer cleanup done by the provider), atomically. */
    @Transaction suspend fun deleteCommitmentCascade(id: String, clearTimer: Boolean) { deleteRecordsOf(id); deleteCommitment(id); if (clearTimer) clearTimer() }
    /** Timer + record updates that the web app made in sequence, done in one transaction. */
    @Transaction suspend fun saveTimerAndRecord(timer: TimerStateEntity?, record: DayRecordEntity?) {
        if (record != null) upsertRecords(listOf(record))
        if (timer != null) upsertTimer(timer) else clearTimer()
    }
    /** Transactional bulk import used by the legacy-data migration. */
    @Transaction suspend fun importAll(cs: List<CommitmentEntity>, rs: List<DayRecordEntity>, t: TimerStateEntity?) {
        cs.forEach { upsertCommitment(it) }; upsertRecords(rs); if (t != null) upsertTimer(t)
    }
}

@Database(entities = [CommitmentEntity::class, DayRecordEntity::class, TimerStateEntity::class], version = 1, exportSchema = true)
abstract class AstraDatabase : RoomDatabase() {
    abstract fun dao(): ArchitectDao
    companion object {
        @Volatile private var instance: AstraDatabase? = null
        fun get(context: Context): AstraDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AstraDatabase::class.java, "the-architect.db").build().also { instance = it }
        }
    }
}
