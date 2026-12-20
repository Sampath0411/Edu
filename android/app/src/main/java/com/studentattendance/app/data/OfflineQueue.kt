package com.studentattendance.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "pending_marks")
data class PendingMarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sectionId: String,
    val sessionJson: String,
    val recordsJson: String,
    val reason: String?,
    val createdAt: Long,
    val markedBy: String,
)

@Dao
interface PendingMarkDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PendingMarkEntity): Long

    @Query("SELECT * FROM pending_marks ORDER BY createdAt ASC, id ASC")
    suspend fun getAll(): List<PendingMarkEntity>

    @Query("DELETE FROM pending_marks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM pending_marks")
    fun observeCount(): Flow<Int>
}

@Database(entities = [PendingMarkEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pendingMarkDao(): PendingMarkDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "student-attendance.db",
            ).fallbackToDestructiveMigration().build().also { instance = it }
        }
    }
}

data class FlushResult(val synced: Int, val failed: Int, val lastError: String?)

/** Room-backed queue for attendance batches saved while offline. */
class OfflineQueue(
    private val dao: PendingMarkDao,
    private val api: SupabaseService,
    private val json: Json,
) {
    suspend fun enqueue(
        sectionId: String,
        session: SessionInput,
        records: List<AttendanceRowInput>,
        reason: String?,
        markedBy: String,
    ): Long = dao.insert(
        PendingMarkEntity(
            sectionId = sectionId,
            sessionJson = json.encodeToString(session),
            recordsJson = json.encodeToString(records),
            reason = reason,
            createdAt = System.currentTimeMillis(),
            markedBy = markedBy,
        ),
    )

    suspend fun count(): Int = dao.getAll().size

    suspend fun flush(): FlushResult {
        val pending = dao.getAll()
        var synced = 0
        var failed = 0
        var lastError: String? = null
        for (item in pending) {
            try {
                val session = json.decodeFromString<SessionInput>(item.sessionJson)
                val records = json.decodeFromString<List<AttendanceRowInput>>(item.recordsJson)
                api.rpcRaw(
                    "save_attendance_batch",
                    SupabaseService.buildJsonObject {
                        put("p_section_id", kotlinx.serialization.json.JsonPrimitive(item.sectionId))
                        put("p_session", json.encodeToJsonElement(SessionInput.serializer(), session))
                        put("p_records", json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(AttendanceRowInput.serializer()), records))
                        if (item.reason != null) put("p_reason", kotlinx.serialization.json.JsonPrimitive(item.reason))
                        else put("p_reason", kotlinx.serialization.json.JsonNull)
                    },
                )
                dao.delete(item.id)
                synced++
            } catch (e: Throwable) {
                failed++
                lastError = e.message ?: "Could not sync."
            }
        }
        return FlushResult(synced, failed, lastError)
    }
}
