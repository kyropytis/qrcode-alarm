package com.example.qrwecker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.qrwecker.MainActivity
import com.example.qrwecker.R
import com.example.qrwecker.alarm.AlarmManagerHelper
import com.example.qrwecker.data.PreferencesManager
import java.util.Calendar
import java.util.Locale

class AlarmWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // Also update when we receive a custom refresh action from the alarm scheduler
        if (intent.action == ACTION_REFRESH_WIDGET) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, AlarmWidget::class.java))
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.example.qrwecker.REFRESH_WIDGET"

        /** Call this after any alarm change to push a widget update */
        fun requestUpdate(context: Context) {
            val intent = Intent(context, AlarmWidget::class.java).apply {
                action = ACTION_REFRESH_WIDGET
            }
            context.sendBroadcast(intent)
        }

        fun updateWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val prefs = PreferencesManager(context)
            val nextAlarm = AlarmManagerHelper.getNextAlarmTime(prefs)

            val views = RemoteViews(context.packageName, R.layout.widget_alarm)

            // Tap opens the app
            val openAppIntent = Intent(context, MainActivity::class.java)
            val openAppPending = PendingIntent.getActivity(
                context, 0, openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openAppPending)

            if (nextAlarm != null) {
                val now = Calendar.getInstance()
                val diffMillis = nextAlarm.timeInMillis - now.timeInMillis
                val diffHours = diffMillis / 3_600_000.0

                if (diffHours <= 12.0) {
                    // Within 12 hours — show full info
                    val timeString = String.format(
                        Locale.getDefault(), "%02d:%02d",
                        nextAlarm.get(Calendar.HOUR_OF_DAY),
                        nextAlarm.get(Calendar.MINUTE)
                    )
                    val dayName = when (nextAlarm.get(Calendar.DAY_OF_WEEK)) {
                        Calendar.MONDAY -> "Montag"
                        Calendar.TUESDAY -> "Dienstag"
                        Calendar.WEDNESDAY -> "Mittwoch"
                        Calendar.THURSDAY -> "Donnerstag"
                        Calendar.FRIDAY -> "Freitag"
                        Calendar.SATURDAY -> "Samstag"
                        Calendar.SUNDAY -> "Sonntag"
                        else -> ""
                    }
                    val inMinutes = (diffMillis / 60_000).toInt()
                    val inLabel = if (inMinutes < 60) "in ${inMinutes}min"
                    else "in ${inMinutes / 60}h ${inMinutes % 60}min"

                    views.setTextViewText(R.id.widget_time, timeString)
                    views.setTextViewText(R.id.widget_day, "$dayName · $inLabel")
                    views.setTextViewText(R.id.widget_label, "NÄCHSTER WECKER")
                } else {
                    // Alarm exists but > 12 hours away
                    val timeString = String.format(
                        Locale.getDefault(), "%02d:%02d",
                        nextAlarm.get(Calendar.HOUR_OF_DAY),
                        nextAlarm.get(Calendar.MINUTE)
                    )
                    val dayName = when (nextAlarm.get(Calendar.DAY_OF_WEEK)) {
                        Calendar.MONDAY -> "Montag"
                        Calendar.TUESDAY -> "Dienstag"
                        Calendar.WEDNESDAY -> "Mittwoch"
                        Calendar.THURSDAY -> "Donnerstag"
                        Calendar.FRIDAY -> "Freitag"
                        Calendar.SATURDAY -> "Samstag"
                        Calendar.SUNDAY -> "Sonntag"
                        else -> ""
                    }
                    views.setTextViewText(R.id.widget_time, timeString)
                    views.setTextViewText(R.id.widget_day, dayName)
                    views.setTextViewText(R.id.widget_label, "NÄCHSTER WECKER")
                }
            } else {
                // No alarm scheduled
                views.setTextViewText(R.id.widget_time, "--:--")
                views.setTextViewText(R.id.widget_day, "Kein Wecker aktiv")
                views.setTextViewText(R.id.widget_label, "QR WECKER")
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
