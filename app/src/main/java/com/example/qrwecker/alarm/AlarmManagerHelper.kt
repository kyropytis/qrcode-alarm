package com.example.qrwecker.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.qrwecker.data.PreferencesManager
import java.util.Calendar

object AlarmManagerHelper {

    private const val ALARM_REQUEST_CODE = 1001

    private fun calendarDayToDayId(calendarDay: Int): Int {
        return when (calendarDay) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            Calendar.SUNDAY -> 7
            else -> 1
        }
    }

    fun getNextAlarmTime(prefs: PreferencesManager): Calendar? {
        val now = Calendar.getInstance()

        for (dayOffset in 0..7) {
            val candidateCal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, dayOffset)
            }
            val dayId = calendarDayToDayId(candidateCal.get(Calendar.DAY_OF_WEEK))

            if (prefs.isDayEnabled(dayId)) {
                val alarmHour = prefs.getDayHour(dayId)
                val alarmMinute = prefs.getDayMinute(dayId)

                candidateCal.apply {
                    set(Calendar.HOUR_OF_DAY, alarmHour)
                    set(Calendar.MINUTE, alarmMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }

                if (candidateCal.after(now)) {
                    return candidateCal
                }
            }
        }
        return null
    }

    fun scheduleNextAlarm(context: Context) {
        val prefs = PreferencesManager(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java)

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nextAlarmCal = getNextAlarmTime(prefs)
        if (nextAlarmCal == null) {
            alarmManager.cancel(pendingIntent)
            com.example.qrwecker.widget.AlarmWidget.requestUpdate(context)
            return
        }

        val showIntent = Intent(context, com.example.qrwecker.MainActivity::class.java)
        val showPendingIntent = PendingIntent.getActivity(
            context,
            0,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val alarmClockInfo = AlarmManager.AlarmClockInfo(nextAlarmCal.timeInMillis, showPendingIntent)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        nextAlarmCal.timeInMillis,
                        pendingIntent
                    )
                }
            } else {
                alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
        
        com.example.qrwecker.widget.AlarmWidget.requestUpdate(context)
    }

    fun cancelAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
        com.example.qrwecker.widget.AlarmWidget.requestUpdate(context)
    }

    fun triggerTestAlarm(context: Context) {
        val intent = Intent(context, AlarmReceiver::class.java)
        context.sendBroadcast(intent)
    }
}
