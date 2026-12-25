package com.example.utils

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.config.DevOpsStrings

object BuildNotificationHelper {

    const val CHANNEL_ID = "giti_build_events"
    const val EXTRA_REPO_OWNER = "giti_notif_repo_owner"
    const val EXTRA_REPO_NAME = "giti_notif_repo_name"
    const val EXTRA_RUN_ID = "giti_notif_run_id"
    const val EXTRA_OPEN_ACTIONS_TAB = "giti_notif_open_actions"

    fun ensureChannel(context: Context, strings: DevOpsStrings) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    strings.notifChannelName,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = strings.notifChannelDesc
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun notifyBuildEvent(
        context: Context,
        strings: DevOpsStrings,
        owner: String,
        repoName: String,
        runId: Long,
        title: String,
        body: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context, strings)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_REPO_OWNER, owner)
            putExtra(EXTRA_REPO_NAME, repoName)
            putExtra(EXTRA_RUN_ID, runId)
            putExtra(EXTRA_OPEN_ACTIONS_TAB, true)
        }
        val requestCode = (owner + "/" + repoName + ":" + runId).hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(requestCode, notification)
        }
    }
}
