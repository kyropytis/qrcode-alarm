package com.example.qrwecker.data

import android.content.Context
import android.content.SharedPreferences

data class DayAlarm(
    val dayId: Int, // 1=Montag, 2=Dienstag, ..., 7=Sonntag
    val dayName: String,
    val shortName: String,
    val hour: Int,
    val minute: Int,
    val isEnabled: Boolean
)

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("qr_wecker_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_TARGET_QR_CODE = "target_qr_code"
        private const val KEY_AUDIO_VOLUME = "audio_volume_percent"
        private const val KEY_AUDIO_PITCH = "audio_pitch"
        private const val KEY_AUDIO_SPEED = "audio_speed"
        private const val KEY_AUDIO_RANDOMIZER = "audio_randomizer_enabled"

        const val DEFAULT_QR_CODE = "QR_WECKER_SECRET_KEY_12345"

        val DAY_NAMES = listOf(
            Triple(1, "Montag", "Mo"),
            Triple(2, "Dienstag", "Di"),
            Triple(3, "Mittwoch", "Mi"),
            Triple(4, "Donnerstag", "Do"),
            Triple(5, "Freitag", "Fr"),
            Triple(6, "Samstag", "Sa"),
            Triple(7, "Sonntag", "So")
        )
    }

    var targetQrCode: String
        get() = prefs.getString(KEY_TARGET_QR_CODE, DEFAULT_QR_CODE) ?: DEFAULT_QR_CODE
        set(value) = prefs.edit().putString(KEY_TARGET_QR_CODE, value).apply()

    var audioVolumePercent: Int
        get() = prefs.getInt(KEY_AUDIO_VOLUME, 100)
        set(value) = prefs.edit().putInt(KEY_AUDIO_VOLUME, value.coerceIn(50, 100)).apply()

    var audioPitch: Float
        get() = prefs.getFloat(KEY_AUDIO_PITCH, 1.0f)
        set(value) = prefs.edit().putFloat(KEY_AUDIO_PITCH, value.coerceIn(0.5f, 2.0f)).apply()

    var audioSpeed: Float
        get() = prefs.getFloat(KEY_AUDIO_SPEED, 1.0f)
        set(value) = prefs.edit().putFloat(KEY_AUDIO_SPEED, value.coerceIn(0.5f, 2.0f)).apply()

    /**
     * If enabled, the alarm varies pitch & speed randomly on every ring AND
     * every loop, so the brain can't get used to a constant tone.
     */
    var audioRandomizerEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUDIO_RANDOMIZER, true)
        set(value) = prefs.edit().putBoolean(KEY_AUDIO_RANDOMIZER, value).apply()

    fun getDayHour(dayId: Int): Int {
        val defaultHour = if (dayId in 1..5) 7 else 9
        return prefs.getInt("day_${dayId}_hour", defaultHour)
    }

    fun setDayHour(dayId: Int, hour: Int) {
        prefs.edit().putInt("day_${dayId}_hour", hour).apply()
    }

    fun getDayMinute(dayId: Int): Int {
        return prefs.getInt("day_${dayId}_minute", 0)
    }

    fun setDayMinute(dayId: Int, minute: Int) {
        prefs.edit().putInt("day_${dayId}_minute", minute).apply()
    }

    fun isDayEnabled(dayId: Int): Boolean {
        val defaultEnabled = dayId in 1..5
        return prefs.getBoolean("day_${dayId}_enabled", defaultEnabled)
    }

    fun setDayEnabled(dayId: Int, enabled: Boolean) {
        prefs.edit().putBoolean("day_${dayId}_enabled", enabled).apply()
    }

    fun getAllDayAlarms(): List<DayAlarm> {
        return DAY_NAMES.map { (id, name, short) ->
            DayAlarm(
                dayId = id,
                dayName = name,
                shortName = short,
                hour = getDayHour(id),
                minute = getDayMinute(id),
                isEnabled = isDayEnabled(id)
            )
        }
    }
}
