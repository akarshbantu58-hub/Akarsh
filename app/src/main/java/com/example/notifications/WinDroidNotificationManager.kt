package com.example.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Manages Android notifications for VM lifecycle events and online QEMU firmware downloads.
 * Respects Android 13+ (API 33+) POST_NOTIFICATIONS runtime permission gracefully.
 */
class WinDroidNotificationManager(private val context: Context) {

    fun ensureChannelsCreated() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val vmChannel = NotificationChannel(
                CHANNEL_VM_STATUS,
                "VM Status & Activity",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Alerts when Windows virtual machines start, pause, stop, or encounter errors."
            }
            val firmwareChannel = NotificationChannel(
                CHANNEL_FIRMWARE,
                "QEMU Firmware Downloads",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Progress updates for online UEFI OVMF and QEMU BIOS firmware downloads."
            }
            manager.createNotificationChannel(vmChannel)
            manager.createNotificationChannel(firmwareChannel)
        }
    }

    fun hasNotificationAccess(): Boolean {
        val managerEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED && managerEnabled
        } else {
            managerEnabled
        }
    }

    fun buildAppNotificationSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun notifyAccessEnabled() {
        if (!hasNotificationAccess()) return
        ensureChannelsCreated()
        val notification = NotificationCompat.Builder(context, CHANNEL_VM_STATUS)
            .setSmallIcon(R.drawable.ic_notification_windroid)
            .setContentTitle("WinDroid 11 Notifications Active")
            .setContentText("You will receive live VM status and QEMU firmware download alerts.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(launchMainPendingIntent())
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_WELCOME, notification)
        }
    }

    @SuppressLint("MissingPermission")
    fun notifyVmStatus(
        vmName: String,
        statusTitle: String,
        detail: String,
        ongoing: Boolean = false,
    ) {
        if (!hasNotificationAccess()) return
        ensureChannelsCreated()
        val notification = NotificationCompat.Builder(context, CHANNEL_VM_STATUS)
            .setSmallIcon(R.drawable.ic_notification_windroid)
            .setContentTitle("$vmName — $statusTitle")
            .setContentText(detail)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setContentIntent(launchMainPendingIntent())
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_VM_STATUS, notification)
        }
    }

    @SuppressLint("MissingPermission")
    fun notifyFirmwareDownload(
        title: String,
        detail: String,
        progressPercent: Int? = null,
        done: Boolean = false,
    ) {
        if (!hasNotificationAccess()) return
        ensureChannelsCreated()
        val builder = NotificationCompat.Builder(context, CHANNEL_FIRMWARE)
            .setSmallIcon(R.drawable.ic_notification_windroid)
            .setContentTitle(title)
            .setContentText(detail)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(!done)
            .setAutoCancel(done)
            .setContentIntent(launchMainPendingIntent())
        if (!done && progressPercent != null) {
            builder.setProgress(100, progressPercent.coerceIn(0, 100), false)
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_FIRMWARE, builder.build())
        }
    }

    fun cancelVmNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIF_ID_VM_STATUS)
        }
    }

    private fun launchMainPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_VM_STATUS = "windroid_vm_status"
        const val CHANNEL_FIRMWARE = "windroid_firmware_downloads"
        private const val NOTIF_ID_WELCOME = 1001
        private const val NOTIF_ID_VM_STATUS = 1002
        private const val NOTIF_ID_FIRMWARE = 1003
    }
}
