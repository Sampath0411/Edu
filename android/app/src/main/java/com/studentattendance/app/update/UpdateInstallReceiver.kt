package com.studentattendance.app.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat

/**
 * Receives the status of the PackageInstaller session created in [UpdateManager].
 * The PendingIntent is explicit (targets this receiver), so exported="false" is enough.
 */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != null && action != UpdateManager.ACTION_INSTALL_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(confirm)
                    } catch (_: Throwable) {
                        UpdateManager.onInstallFailed("Could not open the Android installer. Please try again.")
                    }
                } else {
                    UpdateManager.onInstallFailed("Could not open the Android installer. Please try again.")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                // The system replaces the app and restarts it; nothing to do here.
            }
            PackageInstaller.STATUS_FAILURE,
            PackageInstaller.STATUS_FAILURE_BLOCKED,
            PackageInstaller.STATUS_FAILURE_ABORTED,
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
            PackageInstaller.STATUS_FAILURE_INVALID,
            PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateManager.onInstallFailed(friendlyFailure(status))
            else -> UpdateManager.onInstallFailed("The update could not be installed. Please try again.")
        }
    }

    private fun friendlyFailure(status: Int): String = when (status) {
        PackageInstaller.STATUS_FAILURE_BLOCKED ->
            "Android blocked the installation. Allow \"Install unknown apps\" for Student Attendance and try again."
        PackageInstaller.STATUS_FAILURE_ABORTED ->
            "The installation was cancelled. Tap Install to try again."
        PackageInstaller.STATUS_FAILURE_CONFLICT ->
            "The update conflicts with the installed app. Uninstall the old app once, then install the new version."
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
            "This update is not compatible with this device."
        PackageInstaller.STATUS_FAILURE_INVALID ->
            "The downloaded update file was not valid. Please download it again."
        PackageInstaller.STATUS_FAILURE_STORAGE ->
            "Not enough free storage to install the update. Free some space and try again."
        else -> "The update could not be installed. Please try again."
    }
}
