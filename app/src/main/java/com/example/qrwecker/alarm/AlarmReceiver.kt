package com.example.qrwecker.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.qrwecker.AlarmActivity

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Start the foreground service. The AlarmActivity will be opened via
        // FullScreenIntent from the notification (the OS triggers it automatically
        // for high-priority alarm notifications).
        val serviceIntent = Intent(context, AlarmService::class.java).apply {
            action = AlarmService.ACTION_START_ALARM
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        } catch (e: Exception) {
            // Foreground service start blocked (e.g. by OEM restrictions or the
            // test-alarm button). Last resort: open the alarm screen directly so
            // the alarm is at least visible – sound/vibration come from the service.
            Log.e("QrWeckerAlarm", "Could not start AlarmService, opening AlarmActivity directly", e)
            try {
                context.startActivity(
                    Intent(context, AlarmActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                )
            } catch (e2: Exception) {
                Log.e("QrWeckerAlarm", "Fallback also failed", e2)
            }
        }
    }
}
