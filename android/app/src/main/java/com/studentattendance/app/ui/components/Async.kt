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
 */
@Composable
fun <T> useAsync(vararg keys: Any?, loader: suspend () -> T): AsyncHandle<T> {
    var tick by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<Async<T>>(Async.Loading) }
    val keyList = keys.toList()
    LaunchedEffect(tick, keyList) {
        state = Async.Loading
        state = try {
            Async.Success(loader())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Async.Failure(errorMessage(e, "Something went wrong. Please try again."))
        }
    }
    return AsyncHandle(state) { tick++ }
}
