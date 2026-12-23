package com.ymid.wakeonlan.ui.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ymid.wakeonlan.R
import com.ymid.wakeonlan.security.AuthenticatedDeviceActionActivity

object NotificationHelper {

    const val CHANNEL_DEVICE_STATUS = "device_status"
    const val CHANNEL_ACTIONS = "actions"
    const val CHANNEL_ACTION_REQUESTS = "action_requests"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_DEVICE_STATUS,
                context.getString(R.string.notification_channel_device_status),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = context.getString(R.string.notification_channel_device_status_desc) }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ACTIONS,
                context.getString(R.string.notification_channel_actions),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = context.getString(R.string.notification_channel_actions_desc) }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ACTION_REQUESTS,
                context.getString(R.string.notification_channel_action_requests),
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = context.getString(R.string.notification_channel_action_requests_desc) }
        )
    }

    fun sendDeviceOnlineNotification(context: Context, deviceName: String) {
        if (!hasPostNotificationsPermission(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_DEVICE_STATUS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_device_online_title, deviceName))
            .setContentText(context.getString(R.string.notification_device_online_body))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(deviceName.hashCode(), n)
    }

    fun sendDeviceOfflineNotification(context: Context, deviceName: String) {
        if (!hasPostNotificationsPermission(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_DEVICE_STATUS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_device_offline_title, deviceName))
            .setContentText(context.getString(R.string.notification_device_offline_body))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(deviceName.hashCode(), n)
    }

    fun sendWakeSentNotification(context: Context, deviceName: String) {
        if (!hasPostNotificationsPermission(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_ACTIONS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_wake_sent_title))
            .setContentText(context.getString(R.string.notification_wake_sent_body, deviceName))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(("wake_$deviceName").hashCode(), n)
    }

    fun sendShutdownSentNotification(context: Context, deviceName: String) {
        if (!hasPostNotificationsPermission(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_ACTIONS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_shutdown_sent_title))
            .setContentText(context.getString(R.string.notification_shutdown_sent_body, deviceName))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(("shutdown_$deviceName").hashCode(), n)
    }

    /** Tapping it opens the device editor, where an unconfirmed identity can be checked. */
    fun sendShutdownFailedNotification(context: Context, deviceId: Int, deviceName: String, identityNotConfirmed: Boolean) {
        if (!hasPostNotificationsPermission(context)) return
        val body = if (identityNotConfirmed) R.string.notification_shutdown_identity_body
        else R.string.notification_shutdown_failed_body
        val edit = AuthenticatedDeviceActionActivity.createIntent(
            context, deviceId, AuthenticatedDeviceActionActivity.ACTION_EDIT, true
        ).addFlags(AuthenticatedDeviceActionActivity.OUTSIDE_APP_FLAGS)
        val n = NotificationCompat.Builder(context, CHANNEL_ACTION_REQUESTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_shutdown_failed_title, deviceName))
            .setContentText(context.getString(body))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(body)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, "failed_$deviceId".hashCode(), edit,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(("shutdown_$deviceName").hashCode(), n)
    }

    fun sendActionConfirmationNotification(
        context: Context,
        deviceName: String,
        shutdown: Boolean,
        confirmIntent: PendingIntent
    ) {
        if (!hasPostNotificationsPermission(context)) {
            Log.w("NotificationHelper", "Cannot request confirmation: notifications not allowed")
            return
        }
        val title = if (shutdown) R.string.notification_confirm_shutdown_title else R.string.notification_confirm_wake_title
        val n = NotificationCompat.Builder(context, CHANNEL_ACTION_REQUESTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(title, deviceName))
            .setContentText(context.getString(R.string.notification_confirm_action_body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(confirmIntent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(("confirm_$deviceName").hashCode(), n)
    }

    private fun hasPostNotificationsPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }
}
