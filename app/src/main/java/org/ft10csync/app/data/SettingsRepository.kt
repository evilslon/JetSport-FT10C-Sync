package org.ft10csync.app.data

import android.content.Context
import org.ft10csync.app.Ft10cScreenTimeoutScale

/** Keeps persistent preferences out of Activity and presentation code. */
class SettingsRepository(context: Context) {
    private val app = context.applicationContext
    private val settings = app.getSharedPreferences("jetsport_settings", Context.MODE_PRIVATE)

    var language: String
        get() = settings.getString("language", "ru") ?: "ru"
        set(value) { settings.edit().putString("language", value).apply() }

    var automaticTimeSync: Boolean
        get() = settings.getBoolean("auto_time_sync", true)
        set(value) { settings.edit().putBoolean("auto_time_sync", value).apply() }

    var phoneFinderSoundEnabled: Boolean
        get() = settings.getBoolean("phone_finder_sound_enabled", true)
        set(value) { settings.edit().putBoolean("phone_finder_sound_enabled", value).apply() }

    var phoneFinderVibrationEnabled: Boolean
        get() = settings.getBoolean("phone_finder_vibration_enabled", true)
        set(value) { settings.edit().putBoolean("phone_finder_vibration_enabled", value).apply() }

    /** null = system default alarm ringtone; SILENT = explicitly selected silence; otherwise a ringtone URI. */
    var phoneFinderRingtoneUri: String?
        get() = settings.getString("phone_finder_ringtone_uri", null)
        set(value) { settings.edit().apply { if (value == null) remove("phone_finder_ringtone_uri") else putString("phone_finder_ringtone_uri", value) }.apply() }

    var darkTheme: Boolean
        get() = settings.getBoolean("dark_theme", false)
        set(value) { settings.edit().putBoolean("dark_theme", value).apply() }

    /** DMY = dd.MM.yyyy, MDY = MM.dd.yyyy. */
    var dateFormat: String
        get() = settings.getString("date_format", "DMY") ?: "DMY"
        set(value) { settings.edit().putString("date_format", if (value == "MDY") "MDY" else "DMY").apply() }

    /** H24 = 24-hour clock, H12 = 12-hour clock with AM/PM. */
    var timeFormat: String
        get() = settings.getString("time_format", "H24") ?: "H24"
        set(value) { settings.edit().putString("time_format", if (value == "H12") "H12" else "H24").apply() }

    /** FT-10C screen timeout preference, constrained to 5..99 seconds. */
    var deviceScreenTimeoutSeconds: Int
        get() = Ft10cScreenTimeoutScale.secondsAt(
            Ft10cScreenTimeoutScale.indexForSeconds(settings.getInt("device_screen_timeout_seconds", 5))
        )
        set(value) {
            val normalized = Ft10cScreenTimeoutScale.secondsAt(Ft10cScreenTimeoutScale.indexForSeconds(value))
            settings.edit().putInt("device_screen_timeout_seconds", normalized).apply()
        }

    var deviceRaiseToWake: Boolean
        get() = settings.getBoolean("device_raise_to_wake", true)
        set(value) { settings.edit().putBoolean("device_raise_to_wake", value).apply() }

    /** H24 = 24-hour, H12 = 12-hour bracelet display. */
    var deviceTimeFormat: String
        get() = if (settings.getString("device_time_format", "H24") == "H12") "H12" else "H24"
        set(value) { settings.edit().putString("device_time_format", if (value == "H12") "H12" else "H24").apply() }

    /** METRIC = kilometres, IMPERIAL = miles on the bracelet. */
    var deviceMeasurementSystem: String
        get() = if (settings.getString("device_measurement_system", "METRIC") == "IMPERIAL") "IMPERIAL" else "METRIC"
        set(value) { settings.edit().putString("device_measurement_system", if (value == "IMPERIAL") "IMPERIAL" else "METRIC").apply() }

    var batteryA2LastResponseAt: Long
        get() = settings.getLong("battery_a2_last_request_at", 0L)
        set(value) { settings.edit().putLong("battery_a2_last_request_at", value).apply() }

    /** Last valid proprietary A2 battery percentage, retained for UI restoration. */
    var lastBatteryPercent: Int?
        get() = if (settings.contains("battery_a2_last_percent")) {
            settings.getInt("battery_a2_last_percent", 0).coerceIn(0, 100)
        } else null
        set(value) {
            settings.edit().apply {
                if (value == null) remove("battery_a2_last_percent")
                else putInt("battery_a2_last_percent", value.coerceIn(0, 100))
            }.apply()
        }

}
