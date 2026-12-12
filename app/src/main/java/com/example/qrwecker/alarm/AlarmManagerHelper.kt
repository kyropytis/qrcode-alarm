package com.example.qrwecker.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.qrwecker.data.PreferencesManager
import java.util.Calendar

object AlarmManagerHelper {

    private const val TAG = "QrWeckerAlarm"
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

    /**
     * (Re-)arms the next alarm with a robust fallback chain:
     *  1. setAlarmClock              – best: shows in status bar, survives Doze, exact
     *  2. setExactAndAllowWhileIdle  – exact even in Doze, needs SCHEDULE_EXACT_ALARM
     *  3. setAndAllowWhileIdle       – last resort, may be delayed by the OS but still fires
     */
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

        var armed = false
        // 1) Preferred: exact alarm clock (shows the alarm icon in the status bar)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            try {
                alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
                armed = true
            } catch (e: SecurityException) {
                Log.w(TAG, "setAlarmClock denied, falling back", e)
            }
        }
        // 2) Exact + while idle (still needs the exact-alarm permission on S+)
        if (!armed) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    nextAlarmCal.timeInMillis,
                    pendingIntent
                )
                armed = true
            } catch (e: SecurityException) {
                Log.w(TAG, "setExactAndAllowWhileIdle denied, falling back", e)
            }
        }
        // 3) Inexact but always allowed – better late than never
        if (!armed) {
            try {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    nextAlarmCal.timeInMillis,
                    pendingIntent
                )
                armed = true
            } catch (e: Exception) {
                Log.e(TAG, "Could not schedule any alarm", e)
            }
        }

        com.example.qrwecker.widget.AlarmWidget.requestUpdate(context)
    }

    /**
     * Self-healing: if the OS dropped our alarm (battery optimizer, reboot without
     * boot receiver, canceled PendingIntent, ...) but the settings still say an
     * alarm should exist, re-arm it. Safe to call frequently – it is a no-op
     * when the alarm is already correctly scheduled.
     */
    fun healAlarm(context: Context) {
        try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val expected = getNextAlarmTime(PreferencesManager(context))
            val scheduled = alarmManager.nextAlarmClock

            val needsHeal = when {
                expected == null -> scheduled != null // nothing should be ringing, but something is armed
                scheduled == null -> true              // alarm missing -> re-arm
                else -> scheduled.triggerTime != expected.timeInMillis // wrong time -> re-arm
            }
            if (needsHeal) {
                Log.i(TAG, "healAlarm: re-arming alarm (scheduled=${scheduled?.triggerTime}, expected=${expected?.timeInMillis})")
                if (expected == null) {
                    val pendingIntent = PendingIntent.getBroadcast(
                        context,
                        ALARM_REQUEST_CODE,
                        Intent(context, AlarmReceiver::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmManager.cancel(pendingIntent)
                    com.example.qrwecker.widget.AlarmWidget.requestUpdate(context)
                } else {
                    scheduleNextAlarm(context)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "healAlarm failed", e)
        }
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
