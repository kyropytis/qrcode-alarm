package com.example.qrwecker.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Makes sure the alarm is ALWAYS rescheduled when something changes the
 * system state, e.g.:
 *  - ACTION_BOOT_COMPLETED:        device rebooted -> alarms are gone
 *  - ACTION_MY_PACKAGE_REPLACED:   app updated via Play Store / adb
 *  - ACTION_TIME_CHANGED:          clock set/changed manually or by network
 *  - ACTION_TIMEZONE_CHANGED:      timezone changed (e.g. airplane mode abroad)
 *  - Anything else (e.g. quickboot poweron on Samsung & Co.):
 *    idempotent reschedule as a safety net.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Idempotent: just recompute and re-arm the next alarm.
        AlarmManagerHelper.scheduleNextAlarm(context)
    }
}