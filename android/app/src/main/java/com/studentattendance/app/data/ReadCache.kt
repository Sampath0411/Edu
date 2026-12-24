package com.studentattendance.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.util.Locale

data class CacheStatus(
    val usingCache: Boolean = false,
    val savedAt: Long? = null,
)

/**
 * Per-user offline read cache backed by Room (`read_cache`). Student and
 * representative reads write on success and fall back to the last saved copy
 * only when the failure looks like a connectivity problem. Admin tools and
 * reports never call this, so they stay online-only.
 */
class ReadCache(private val dao: ReadCacheDao, private val json: Json) {
    private val _status = MutableStateFlow(CacheStatus())
    val status: StateFlow<CacheStatus> = _status.asStateFlow()

    suspend fun <T> readWithSerializer(
        userId: String?,
        cacheKey: String,
        serializer: KSerializer<T>,
        fetcher: suspend () -> T,
    ): T {
        return try {
            val data = fetcher()
            markFresh()
            if (!userId.isNullOrBlank()) {
                try {
                    val savedAt = System.currentTimeMillis()
                    dao.put(
                        ReadCacheEntity(
                            key = entryKey(userId, cacheKey),
                            userId = userId,
                            cacheKey = cacheKey,
                            data = json.encodeToString(serializer, data),
                            savedAt = savedAt,
                        ),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Cache failures must never break live reads.
                }
            }
            data
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (!userId.isNullOrBlank() && isOfflineLikeError(e)) {
                val cached = try {
                    dao.get(entryKey(userId, cacheKey))
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
                if (cached != null) {
                    val decoded = try {
                        json.decodeFromString(serializer, cached.data)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        null
                    }
                    if (decoded != null) {
                        markFallback(cached.savedAt)
                        return decoded
                    }
                }
            }
            throw e
        }
    }

    suspend fun clearForUser(userId: String) {
        if (userId.isBlank()) return
        try {
            dao.deleteForUser(userId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    suspend fun clearOtherUsers(userId: String) {
        if (userId.isBlank()) return
        try {
            dao.deleteOtherUsers(userId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    suspend fun clearAll() {
        try {
            dao.clear()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
        _status.value = CacheStatus(usingCache = false, savedAt = null)
    }

    private fun markFallback(savedAt: Long) {
        _status.value = CacheStatus(usingCache = true, savedAt = savedAt)
    }

    private fun markFresh() {
        if (_status.value.usingCache) {
            _status.value = _status.value.copy(usingCache = false)
        }
    }

    private fun entryKey(userId: String, cacheKey: String): String = "$userId:$cacheKey"
}

/** Cached read helper mirroring the web's `cachedRead` query wrapper. */
suspend inline fun <reified T> ReadCache.read(
    userId: String?,
    cacheKey: String,
    noinline fetcher: suspend () -> T,
): T = readWithSerializer(userId, cacheKey, serializer<T>(), fetcher)

/** Like [read] but returns [fallback] when a read fails and no cached copy exists. */
suspend inline fun <reified T> ReadCache.readOr(
    userId: String?,
    cacheKey: String,
    fallback: T,
    noinline fetcher: suspend () -> T,
): T = try {
    read(userId, cacheKey, fetcher)
} catch (e: CancellationException) {
    throw e
} catch (_: Throwable) {
    fallback
}

fun isOfflineLikeError(error: Throwable): Boolean {
    if (error is ApiException) {
        if (error.status == 0) return true
        if (error.status == 408 || error.status == 504) return true
    }
    val message = (error.message ?: "").lowercase(Locale.US)
    if (message.isBlank()) return false
    val regex = Regex(
        "failed to fetch|networkerror|network request failed|load failed|fetch failed|" +
            "internet connection|timeout|timed out|offline|err_internet_disconnected|could not reach the server",
    )
    return regex.containsMatchIn(message)
}
