package com.studentattendance.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.studentattendance.app.util.errorMessage
import kotlinx.coroutines.CancellationException

sealed interface Async<out T> {
    data object Loading : Async<Nothing>
    data class Success<T>(val data: T) : Async<T>
    data class Failure(val message: String) : Async<Nothing>
}

class AsyncHandle<T>(val state: Async<T>, val reload: () -> Unit) {
    /** Convenience accessor for the loaded value, or null while loading / on failure. */
    val dataOrNull: T? get() = (state as? Async.Success<T>)?.data
}

/**
 * Runs a suspending loader whenever [keys] change or [reload] is invoked.
 *
 * Integer keys are the sync version (`state.dataVersion`). When only those change
 * (15s auto-sync poll, resume, post-write bump) the loader re-runs in the
 * background and the already-loaded data stays on screen, so polling never
 * flashes a spinner. Changing any other key (date, section, subject…) starts a
 * fresh load and shows the loading state again.
 */
@Composable
fun <T> useAsync(vararg keys: Any?, loader: suspend () -> T): AsyncHandle<T> {
    var tick by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<Async<T>>(Async.Loading) }
    var lastScope by remember { mutableStateOf<List<Any?>?>(null) }
    val keyList = keys.toList()
    val scope = keyList.filter { it !is Int }
    LaunchedEffect(tick, keyList) {
        val backgroundRefresh = scope == lastScope && state is Async.Success
        lastScope = scope
        if (!backgroundRefresh) state = Async.Loading
        state = try {
            Async.Success(loader())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Keep showing the last good data if a background refresh fails;
            // surface the error when there is nothing valid on screen yet.
            if (backgroundRefresh) state else Async.Failure(errorMessage(e, "Something went wrong. Please try again."))
        }
    }
    return AsyncHandle(state) { tick++ }
}
