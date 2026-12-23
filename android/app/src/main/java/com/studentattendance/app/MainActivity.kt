package com.studentattendance.app

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studentattendance.app.ui.AppRoot
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.theme.StudentAttendanceTheme
import com.studentattendance.app.update.UpdateManager
import com.studentattendance.app.update.UpdateScheduler

private fun Context.findActivityOrNull(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return current as? FragmentActivity
}

class MainActivity : FragmentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Let the system splash exit on the first frame. The Compose StartupSplash
        // already stays up while booting, and holding the system splash overlay here
        // hid that animation on Android 10 and earlier while booting finished.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UpdateScheduler.schedule(applicationContext)
        viewModel.handleNotificationIntent(intent)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            StudentAttendanceTheme(state.theme) {
                AppRoot(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleNotificationIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
        // In-app updater: continue a pending install when returning from settings/installer,
        // and run a throttled (at most every 6 h) background check for a newer release.
        UpdateManager.onAppResumed(applicationContext)
        UpdateManager.checkInBackground(applicationContext)
        com.studentattendance.app.widgets.WidgetScheduler.refreshIfWidgets(applicationContext)
    }

    companion object {
        const val EXTRA_NOTIFICATION_LINK = "notification_link"
    }
}

/** Triggers the platform BiometricPrompt (fingerprint/face/device credential). */
fun promptBiometric(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onFailure: (String?) -> Unit,
) {
    val strongOrCredential = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    } else {
        BiometricManager.Authenticators.BIOMETRIC_WEAK
    }
    val manager = BiometricManager.from(activity)
    if (manager.canAuthenticate(strongOrCredential) != BiometricManager.BIOMETRIC_SUCCESS) {
        onFailure("Set up a screen lock or fingerprint on this device to use quick sign-in.")
        return
    }
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_USER_CANCELED
                ) {
                    onFailure(null)
                } else {
                    onFailure(errString.toString())
                }
            }
        },
    )
    val builder = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(strongOrCredential)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        builder.setNegativeButtonText("Use password")
    }
    try {
        prompt.authenticate(builder.build())
    } catch (e: Throwable) {
        onFailure(e.message ?: "Quick sign-in is not available right now.")
    }
}

@Composable
fun rememberBiometricLauncher(
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onFailure: (String?) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    return {
        val activity = context.findActivityOrNull()
        if (activity == null) {
            onFailure("Quick sign-in is not available right now.")
        } else {
            promptBiometric(activity, title, subtitle, onSuccess, onFailure)
        }
    }
}
