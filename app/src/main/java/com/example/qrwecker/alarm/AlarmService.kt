package com.example.qrwecker.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.qrwecker.AlarmActivity
import com.example.qrwecker.R
import com.example.qrwecker.data.PreferencesManager

class AlarmService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var usedFallbackTone = false

    companion object {
        private const val TAG = "QrWeckerService"
        const val CHANNEL_ID = "qr_wecker_channel"
        const val NOTIFICATION_ID = 999
        const val ACTION_START_ALARM = "ACTION_START_ALARM"
        const val ACTION_STOP_ALARM = "ACTION_STOP_ALARM"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP_ALARM) {
            stopAlarm()
            stopSelf()
            return START_NOT_STICKY
        }

        // Go foreground first. If that fails (e.g. FGS restrictions), keep ringing anyway –
        // an alarm that cannot be heard is worse than one without a notification.
        try {
            startForeground(NOTIFICATION_ID, createNotification())
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed, continuing without notification", e)
        }
        acquireWakeLock()
        startRingingAndVibrating()

        return START_STICKY
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            @Suppress("DEPRECATION")
            wakeLock = powerManager.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "QRWecker:AlarmWakeLock"
            )
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(10 * 60 * 1000L) // 10 minutes timeout
        }
    }

    private fun startRingingAndVibrating() {
        if (mediaPlayer == null) {
            // 1) Try the custom alarm sound, 2) fall back to the system alarm tone.
            val customUri = Uri.parse("android.resource://$packageName/${R.raw.woeoeoeoe_woeoeoeoeoe_woeoeoeoe}")
            var player = buildAlarmPlayer(customUri)
            if (player == null) {
                Log.w(TAG, "Custom alarm sound failed, using system alarm tone")
                usedFallbackTone = true
                val systemUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                player = buildAlarmPlayer(systemUri)
            }
            if (player == null) {
                Log.e(TAG, "No audio available – alarm will vibrate only")
            }
            mediaPlayer = player
        }

        // Vibration pattern (repeated forever until stopped)
        try {
            vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }

            val pattern = longArrayOf(0, 500, 500)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Vibration failed", e)
        }
    }

    /**
     * Builds a looping alarm player for [uri] on the ALARM audio stream.
     * Returns null if the sound cannot be played (caller then falls back).
     */
    private fun buildAlarmPlayer(uri: Uri): MediaPlayer? {
        val prefs = PreferencesManager(applicationContext)
        val volFloat = (prefs.audioVolumePercent / 100f).coerceIn(0.5f, 1.0f)
        val randomizerOn = prefs.audioRandomizerEnabled
        val (pitchFloat, speedFloat) = if (randomizerOn) randomizedAudioParams(prefs) else {
            prefs.audioPitch.coerceIn(0.5f, 2.0f) to prefs.audioSpeed.coerceIn(0.5f, 2.0f)
        }

        return try {
            MediaPlayer().apply {
                setDataSource(applicationContext, uri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                if (randomizerOn) {
                    // Randomizer mode: play once, then re-randomize pitch/speed and
                    // replay – every loop sounds different.
                    isLooping = false
                    setOnCompletionListener {
                        try {
                            val (p, s) = randomizedAudioParams(prefs)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                playbackParams = PlaybackParams().apply {
                                    pitch = p
                                    speed = s
                                }
                            }
                            seekTo(0)
                            start()
                        } catch (e: Exception) {
                            Log.e(TAG, "Randomizer loop restart failed", e)
                        }
                    }
                } else {
                    isLooping = true
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    playbackParams = PlaybackParams().apply {
                        pitch = pitchFloat
                        speed = speedFloat
                    }
                }
                setVolume(volFloat, volFloat)
                // If playback breaks mid-alarm (audio focus loss, device change, ...),
                // switch to the system tone instead of going silent.
                setOnErrorListener { _, _, _ ->
                    Handler(Looper.getMainLooper()).post { switchToFallbackTone() }
                    true
                }
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not play $uri", e)
            null
        }
    }

    /**
     * Random pitch & speed around the user's base settings:
     *  - pitch:   base * 0.75 .. 1.30  (audibly different, still tolerable)
     *  - speed:   base * 0.80 .. 1.25
     * Result is coerced into the safe 0.5 .. 2.0 range.
     */
    private fun randomizedAudioParams(prefs: PreferencesManager): Pair<Float, Float> {
        val rnd = java.util.Random()
        val basePitch = prefs.audioPitch.coerceIn(0.5f, 2.0f)
        val baseSpeed = prefs.audioSpeed.coerceIn(0.5f, 2.0f)
        val pitch = (basePitch * (0.75f + rnd.nextFloat() * 0.55f)).coerceIn(0.5f, 2.0f)
        val speed = (baseSpeed * (0.80f + rnd.nextFloat() * 0.45f)).coerceIn(0.5f, 2.0f)
        return pitch to speed
    }

    private fun switchToFallbackTone() {
        if (usedFallbackTone) return
        usedFallbackTone = true
        try {
            releasePlayer()
            val systemUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            mediaPlayer = buildAlarmPlayer(systemUri)
        } catch (e: Exception) {
            Log.e(TAG, "Fallback tone failed", e)
        }
    }

    private fun releasePlayer() {
        try {
            mediaPlayer?.stop()
        } catch (e: IllegalStateException) {
            // Not started / already stopped – ignore
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping player", e)
        }
        try {
            mediaPlayer?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing player", e)
        }
        mediaPlayer = null
    }

    private fun stopAlarm() {
        releasePlayer()

        try {
            vibrator?.cancel()
        } catch (e: Exception) {
            Log.e(TAG, "Error cancelling vibration", e)
        }

        if (wakeLock?.isHeld == true) {
            try {
                wakeLock?.release()
            } catch (e: Exception) {
                Log.e(TAG, "Error releasing wake lock", e)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "QR Wecker Alarm",
                // Must be IMPORTANCE_MAX — only this level guarantees FullScreenIntent fires
                // when screen is off / app is in background
                NotificationManager.IMPORTANCE_MAX
            ).apply {
                description = "Kanal für QR-Wecker Alarme"
                setBypassDnd(true)
                enableLights(true)
                enableVibration(false) // we handle vibration ourselves
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            // Delete and recreate channel to force importance update if already exists
            notificationManager.deleteNotificationChannel(CHANNEL_ID)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val fullScreenIntent = Intent(this, AlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            1337,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Tap-on-notification also opens the AlarmActivity
        val contentIntent = Intent(this, AlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            1338,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("🔔 WECKER KLINGELT!")
            .setContentText("Scanne den QR-Code, um den Wecker zu deaktivieren.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setOngoing(true)
            .setAutoCancel(false)
            .build()
    }

    override fun onDestroy() {
        stopAlarm()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
