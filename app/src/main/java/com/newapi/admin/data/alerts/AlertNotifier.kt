package com.newapi.admin.data.alerts

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.newapi.admin.MainActivity
import com.newapi.admin.R

class AlertNotifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "运营预警", NotificationManager.IMPORTANCE_HIGH).apply { description = "上游余额不足、计费异常、渠道被自动禁用、分组故障，以及站点连不上" },
        )
    }

    /** False when the permission is missing or the user silenced the app or this category. */
    val allowed: Boolean
        get() = manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun post(outcome: AlertOutcome) {
        if (outcome.clearLow) manager.cancel(ID_LOW)
        if (outcome.clearTrouble) manager.cancel(ID_TROUBLE)
        if (outcome.clearChannels) manager.cancel(ID_CHANNELS)
        if (outcome.clearGroups) manager.cancel(ID_GROUPS)
        outcome.low?.let { show(ID_LOW, it) }
        outcome.anomaly?.let { show(ID_ANOMALY, it) }
        outcome.trouble?.let { show(ID_TROUBLE, it) }
        outcome.channels?.let { show(ID_CHANNELS, it) }
        outcome.groups?.let { show(ID_GROUPS, it) }
    }

    fun test() = show(ID_TEST, Alert("预警通知正常", listOf("上游余额不足、渠道被自动禁用或站点连不上时，会像这样提醒你。"), AlertRules.ROUTE_DASHBOARD))

    fun clear() = listOf(ID_LOW, ID_ANOMALY, ID_TROUBLE, ID_TEST, ID_CHANNELS, ID_GROUPS).forEach(manager::cancel)

    @SuppressLint("MissingPermission") // `allowed` covers it.
    private fun show(id: Int, alert: Alert) {
        if (!allowed) return
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_ROUTE, alert.route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        manager.notify(
            id,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_alert)
                .setContentTitle(alert.title)
                .setContentText(alert.lines.firstOrNull())
                .setStyle(NotificationCompat.BigTextStyle().bigText(alert.lines.joinToString("\n")))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .build(),
        )
    }

    companion object {
        const val CHANNEL = "upstream_alerts"
        private const val ID_LOW = 1001
        private const val ID_ANOMALY = 1002
        private const val ID_TROUBLE = 1003
        private const val ID_TEST = 1004
        private const val ID_CHANNELS = 1005
        private const val ID_GROUPS = 1006
    }
}
