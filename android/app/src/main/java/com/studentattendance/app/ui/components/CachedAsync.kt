package com.studentattendance.app.ui.components

import androidx.compose.runtime.Composable
import com.studentattendance.app.ui.AppViewModel
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

private fun cacheUserId(vm: AppViewModel): String? {
    val profile = vm.state.value.profile ?: return null
    return if (profile.role == "student" || profile.role == "cr" || profile.role == "lr") profile.id else null
}

@Composable
fun <T> useCachedAsyncWithSerializer(
    vm: AppViewModel,
    cacheKey: String,
    serializer: KSerializer<T>,
    vararg keys: Any?,
    loader: suspend () -> T,
): AsyncHandle<T> = useAsync(*keys) {
    vm.container.readCache.readWithSerializer(cacheUserId(vm), cacheKey, serializer, loader)
}

@Composable
fun <T> useCachedAsyncOrWithSerializer(
    vm: AppViewModel,
    cacheKey: String,
    serializer: KSerializer<T>,
    fallback: T,
    vararg keys: Any?,
    loader: suspend () -> T,
): AsyncHandle<T> = useAsync(*keys) {
    try {
        vm.container.readCache.readWithSerializer(cacheUserId(vm), cacheKey, serializer, loader)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Throwable) {
        fallback
    }
}

/**
 * Like [useAsync] but goes through the per-user offline read cache. Used only
 * for student and representative reads; admin tools and reports stay online-only.
 */
@Composable
inline fun <reified T> useCachedAsync(
    vm: AppViewModel,
    cacheKey: String,
    vararg keys: Any?,
    noinline loader: suspend () -> T,
): AsyncHandle<T> = useCachedAsyncWithSerializer(vm, cacheKey, serializer<T>(), *keys, loader = loader)

/** Cached read that falls back to [fallback] when offline with no saved copy. */
@Composable
inline fun <reified T> useCachedAsyncOr(
    vm: AppViewModel,
    cacheKey: String,
    fallback: T,
    vararg keys: Any?,
    noinline loader: suspend () -> T,
): AsyncHandle<T> = useCachedAsyncOrWithSerializer(vm, cacheKey, serializer<T>(), fallback, *keys, loader = loader)
