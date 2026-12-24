package com.studentattendance.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeReadCacheDao : ReadCacheDao {
    private val rows = linkedMapOf<String, ReadCacheEntity>()
    var failWrites = false
    var failReads = false

    fun size(): Int = rows.size

    fun contains(key: String): Boolean = rows.containsKey(key)

    override suspend fun put(entity: ReadCacheEntity) {
        if (failWrites) throw IllegalStateException("disk full")
        rows[entity.key] = entity
    }

    override suspend fun get(key: String): ReadCacheEntity? {
        if (failReads) throw IllegalStateException("disk unavailable")
        return rows[key]
    }

    override suspend fun deleteForUser(userId: String) {
        rows.values.removeAll { it.userId == userId }
    }

    override suspend fun deleteOtherUsers(userId: String) {
        rows.values.removeAll { it.userId != userId }
    }

    override suspend fun clear() {
        rows.clear()
    }
}

class ReadCacheTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun liveReadIsReturnedAndCachedPerUser() = runBlocking {
        val dao = FakeReadCacheDao()
        val cache = ReadCache(dao, json)

        val value = cache.read("user-1", "my-attendance") { listOf("present") }

        assertEquals(listOf("present"), value)
        assertTrue(dao.contains("user-1:my-attendance"))
        assertFalse(cache.status.value.usingCache)
    }

    @Test
    fun offlineFailureFallsBackToCachedCopyAndMarksStatus() = runBlocking {
        val dao = FakeReadCacheDao()
        val cache = ReadCache(dao, json)
        cache.read("user-1", "my-attendance") { "saved value" }

        val fallback = cache.read<String>("user-1", "my-attendance") {
            throw ApiException("network down", status = 0)
        }

        assertEquals("saved value", fallback)
        assertTrue(cache.status.value.usingCache)
        assertTrue((cache.status.value.savedAt ?: 0L) > 0L)
    }

    @Test
    fun freshSuccessClearsFallbackFlagAfterOfflineRead() = runBlocking {
        val dao = FakeReadCacheDao()
        val cache = ReadCache(dao, json)
        cache.read("user-1", "key") { "v1" }
        cache.read<String>("user-1", "key") { throw ApiException("timeout", status = 408) }
        assertTrue(cache.status.value.usingCache)

        val fresh = cache.read("user-1", "key") { "v2" }

        assertEquals("v2", fresh)
        assertFalse(cache.status.value.usingCache)
    }

    @Test
    fun nonOfflineFailuresDoNotUseCache() = runBlocking {
        val dao = FakeReadCacheDao()
        val cache = ReadCache(dao, json)
        cache.read("user-1", "key") { "saved" }

        var thrown = false
        try {
            cache.read<String>("user-1", "key") { throw ApiException("unauthorized", status = 401) }
        } catch (e: ApiException) {
            thrown = true
            assertEquals(401, e.status)
        }

        assertTrue(thrown)
        assertFalse(cache.status.value.usingCache)
    }

    @Test
    fun cacheIsIsolatedByUser() = runBlocking {
        val dao = FakeReadCacheDao()
        val cache = ReadCache(dao, json)
        cache.read("user-1", "key") { "user one data" }

        var thrown = false
        try {
            cache.read<String>("user-2", "key") { throw ApiException("offline", status = 0) }
        } catch (_: ApiException) {
            thrown = true
        }

        assertTrue(thrown)
        assertFalse(cache.status.value.usingCache)
    }

    @Test
    fun cacheWriteFailureDoesNotBreakLiveRead() = runBlocking {
        val dao = FakeReadCacheDao().apply { failWrites = true }
        val cache = ReadCache(dao, json)

        val value = cache.read("user-1", "key") { "live data" }

        assertEquals("live data", value)
        assertFalse(cache.status.value.usingCache)
    }

    @Test
    fun cacheReadFailureDoesNotMaskOriginalError() = runBlocking {
        val dao = FakeReadCacheDao().apply { failReads = true }
        val cache = ReadCache(dao, json)

        var thrown = false
        try {
            cache.read<String>("user-1", "missing") { throw ApiException("offline", status = 0) }
        } catch (e: ApiException) {
            thrown = true
        }

        assertTrue(thrown)
    }

    @Test
    fun readOrReturnsFallbackWhenOfflineWithoutCache() = runBlocking {
        val dao = FakeReadCacheDao()
        val cache = ReadCache(dao, json)

        val value = cache.readOr("user-1", "missing", emptyList<String>()) {
            throw ApiException("offline", status = 0)
        }

        assertEquals(emptyList<String>(), value)
    }

    @Test
    fun clearOtherUsersKeepsCurrentUserAndClearAllResetsStatus() = runBlocking {
        val dao = FakeReadCacheDao()
        val cache = ReadCache(dao, json)
        cache.read("user-1", "k1") { "one" }
        cache.read("user-2", "k2") { "two" }
        assertEquals(2, dao.size())

        cache.clearOtherUsers("user-1")
        assertTrue(dao.contains("user-1:k1"))
        assertFalse(dao.contains("user-2:k2"))

        cache.read<String>("user-1", "k1") { throw ApiException("offline", status = 0) }
        assertTrue(cache.status.value.usingCache)

        cache.clearAll()
        assertEquals(0, dao.size())
        assertFalse(cache.status.value.usingCache)
        assertEquals(null, cache.status.value.savedAt)
    }

    @Test
    fun readWithoutUserDoesNotCacheOrFallback() = runBlocking {
        val dao = FakeReadCacheDao()
        val cache = ReadCache(dao, json)
        cache.read<String>(null, "key") { "admin data" }
        assertEquals(0, dao.size())

        var thrown = false
        try {
            cache.read<String>(null, "key") { throw ApiException("offline", status = 0) }
        } catch (_: ApiException) {
            thrown = true
        }
        assertTrue(thrown)
    }

    @Test
    fun offlineErrorClassificationCoversStatusesAndMessages() {
        assertTrue(isOfflineLikeError(ApiException("x", status = 0)))
        assertTrue(isOfflineLikeError(ApiException("x", status = 408)))
        assertTrue(isOfflineLikeError(ApiException("x", status = 504)))
        assertTrue(isOfflineLikeError(RuntimeException("Failed to fetch")))
        assertTrue(isOfflineLikeError(RuntimeException("Request timed out")))
        assertTrue(isOfflineLikeError(RuntimeException("You appear to be offline")))
        assertFalse(isOfflineLikeError(ApiException("Unauthorized", status = 401)))
        assertFalse(isOfflineLikeError(RuntimeException("invalid input")))
    }

    @Test
    fun cancellationIsPropagated() = runBlocking {
        val dao = FakeReadCacheDao()
        val cache = ReadCache(dao, json)
        var cancelled = false
        try {
            cache.read<String>("user-1", "key") { throw CancellationException("cancelled") }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }
}
