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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val attempts: Int = 0,
)

@Dao
interface PendingMarkDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PendingMarkEntity): Long

    @Query("SELECT * FROM pending_marks WHERE markedBy = :userId ORDER BY createdAt ASC, id ASC")
    suspend fun getAllForUser(userId: String): List<PendingMarkEntity>

    @Query("DELETE FROM pending_marks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM pending_marks WHERE markedBy = :userId")
    suspend fun deleteForUser(userId: String)

    @Query("DELETE FROM pending_marks WHERE markedBy != :userId")
    suspend fun deleteOtherUsers(userId: String)

    @Query("UPDATE pending_marks SET attempts = :attempts WHERE id = :id")
    suspend fun updateAttempts(id: Long, attempts: Int)

    @Query("SELECT COUNT(*) FROM pending_marks WHERE markedBy = :userId")
    fun observeCountForUser(userId: String): Flow<Int>
}

@Database(entities = [PendingMarkEntity::class], version = 2, exportSchema = false)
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

data class FlushResult(
    val synced: Int,
    val failed: Int,
    val lastError: String?,
    /** True when no valid session is available; callers should not retry in a loop. */
    val authExpired: Boolean = false,
    /** Rows discarded permanently (validation/permission errors or retry cap). */
    val dropped: Int = 0,
)

/** Room-backed queue for attendance batches saved while offline. */
class OfflineQueue(
    private val dao: PendingMarkDao,
    private val api: SupabaseService,
    private val json: Json,
) {
    private val flushMutex = Mutex()

    suspend fun enqueue(
        sectionId: String,
        session: SessionInput,
        records: List<AttendanceRowInput>,
        reason: String?,
        markedBy: String,
    ): Long = flushMutex.withLock {
        dao.insert(
            PendingMarkEntity(
                sectionId = sectionId,
                sessionJson = json.encodeToString(session),
                recordsJson = json.encodeToString(records),
                reason = reason,
                createdAt = System.currentTimeMillis(),
                markedBy = markedBy,
            ),
        )
    }

    /** Number of queued batches scoped to [userId]. */
    suspend fun count(userId: String): Int {
        if (userId.isBlank()) return 0
        return dao.getAllForUser(userId).size
    }

    fun observeCount(userId: String): Flow<Int> = dao.observeCountForUser(userId)

    /** Remove all queued batches belonging to [userId] (sign-out / account switch). */
    suspend fun clearForUser(userId: String) = flushMutex.withLock {
        if (userId.isNotBlank()) dao.deleteForUser(userId)
    }

    /** Drop queued batches that belong to a different account (user change). */
    suspend fun clearOtherUsers(userId: String) = flushMutex.withLock {
        if (userId.isNotBlank()) dao.deleteOtherUsers(userId) else dao.deleteForUser("")
    }

    suspend fun flush(userId: String): FlushResult = flushMutex.withLock {
        if (userId.isBlank()) {
            return@withLock FlushResult(0, 0, null, authExpired = true)
        }
        val pending = dao.getAllForUser(userId)
        var synced = 0
        var failed = 0
        var dropped = 0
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e.message ?: "Could not sync."
                when (classifyFailure(e)) {
                    FailureKind.PERMANENT -> {
                        // Invalid/permission-rejected payload will never succeed; drop it.
                        dao.delete(item.id)
                        dropped++
                    }
                    FailureKind.AUTH -> {
                        // Session problem: keep the batch for the next signed-in run and
                        // stop immediately so the worker does not spin on 401s.
                        failed++
                        return@withLock FlushResult(
                            synced = synced,
                            failed = failed,
                            lastError = lastError,
                            authExpired = true,
                            dropped = dropped,
                        )
                    }
                    FailureKind.RETRYABLE -> {
                        val nextAttempts = item.attempts + 1
                        if (nextAttempts >= MAX_ATTEMPTS) {
                            dao.delete(item.id)
                            dropped++
                        } else {
                            dao.updateAttempts(item.id, nextAttempts)
                            failed++
                        }
                    }
                }
            }
        }
        FlushResult(synced, failed, lastError, dropped = dropped)
    }

    private enum class FailureKind { PERMANENT, AUTH, RETRYABLE }

    private fun classifyFailure(error: Throwable): FailureKind {
        val apiError = error as? ApiException
        if (apiError == null) {
            // JSON decode failures / serialization errors are permanent.
            return if (error is kotlinx.serialization.SerializationException) FailureKind.PERMANENT
            else FailureKind.RETRYABLE
        }
        return when {
            apiError.status == 401 -> FailureKind.AUTH
            apiError.status == 408 || apiError.status == 429 || apiError.status >= 500 -> FailureKind.RETRYABLE
            apiError.status == 0 -> FailureKind.RETRYABLE
            apiError.status in 400..499 -> FailureKind.PERMANENT
            else -> FailureKind.RETRYABLE
        }
    }

    companion object {
        private const val MAX_ATTEMPTS = 5
    }
}
