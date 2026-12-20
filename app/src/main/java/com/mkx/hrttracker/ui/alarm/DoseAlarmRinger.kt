package com.mkx.hrttracker.ui.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.net.toUri
import com.mkx.hrttracker.model.settings.DoseAlarmSettings
import com.mkx.hrttracker.model.settings.DoseAlarmVibrationPattern

/**
 * Rings and vibrates for the full-screen dose alarm until [stop]. The tone plays on the alarm
 * stream, so it follows the alarm volume rather than the ringer's silent mode. [DoseAlarmActivity]
 * stops it once the alarm is answered, times out or leaves the screen.
 */
internal class DoseAlarmRinger(private val context: Context) {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    fun start(settings: DoseAlarmSettings) {
        stop()
        if (settings.soundEnabled) startSound(settings.soundUri?.toUri())
        if (settings.vibrationEnabled) startVibration(settings.vibrationPattern)
    }

    fun stop() {
        player?.let { mediaPlayer ->
            runCatching { mediaPlayer.stop() }
            mediaPlayer.release()
        }
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun startSound(soundUri: Uri?) {
        // A picked sound that can no longer be read (deleted, access gone) falls back to the
        // device's own rather than leaving the alarm silent.
        val candidates = listOfNotNull(soundUri) + listOf(
            RingtoneManager.TYPE_ALARM,
            RingtoneManager.TYPE_NOTIFICATION,
            RingtoneManager.TYPE_RINGTONE,
        ).mapNotNull { type ->
            runCatching { RingtoneManager.getActualDefaultRingtoneUri(context, type) }.getOrNull()
        }
        player = candidates.firstNotNullOfOrNull(::loopingPlayer)
    }

    private fun loopingPlayer(uri: Uri): MediaPlayer? {
        val mediaPlayer = MediaPlayer()
        return runCatching {
            mediaPlayer.apply {
                setAudioAttributes(AlarmAudioAttributes)
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
        }.onFailure { mediaPlayer.release() }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun startVibration(pattern: DoseAlarmVibrationPattern) {
        val deviceVibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }
        if (deviceVibrator?.hasVibrator() != true) return
        val effect = when (pattern) {
            // Repeated from the start.
            DoseAlarmVibrationPattern.CONTINUOUS -> VibrationEffect.createWaveform(ContinuousMs, 0)
            DoseAlarmVibrationPattern.THREE_PULSES -> VibrationEffect.createWaveform(ThreePulsesMs, -1)
        }
        // Alarm usage keeps it where Do Not Disturb lets alarms through.
        deviceVibrator.vibrate(effect, AlarmAudioAttributes)
        vibrator = deviceVibrator
    }

    private companion object {
        val AlarmAudioAttributes: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        // Off, buzz, pause.
        val ContinuousMs = longArrayOf(0L, 800L, 700L)
        val ThreePulsesMs = longArrayOf(0L, 500L, 400L, 500L, 400L, 500L)
    }
}
