package com.bted.ahsilence.data.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.bted.ahsilence.core.constants.AudioConstants
import com.bted.ahsilence.core.di.AudioEngineLocator
import com.bted.ahsilence.core.logging.AppLogger
import com.bted.ahsilence.domain.port.AudioEngine

class ActiveHumService : Service() {

    private val engine: AudioEngine = AudioEngineLocator.engine

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            AudioConstants.ACTION_START -> {
                try {
                    startForegroundSafely()
                    engine.startAntiNoiseEmission()
                } catch (exception: Exception) {
                    AppLogger.e("Unable to start ANC engine: ${exception.message}")
                    engine.stop()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }

            AudioConstants.ACTION_UPDATE_PARAMS -> {
                val amplitude = intent.getFloatExtra(
                    AudioConstants.EXTRA_AMPLITUDE,
                    AudioConstants.DEFAULT_AMPLITUDE_PERCENT
                )
                val phase = intent.getFloatExtra(
                    AudioConstants.EXTRA_PHASE,
                    AudioConstants.DEFAULT_PHASE_DEGREES
                )
                engine.updateParameters(amplitude, phase)
            }

            AudioConstants.ACTION_STOP -> {
                engine.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        engine.stop()
        engine.release()
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        val notification = NotificationCompat.Builder(this, AudioConstants.NOTIFICATION_CHANNEL_ID)
            .setContentTitle(getString(com.bted.ahsilence.R.string.notification_title))
            .setContentText(getString(com.bted.ahsilence.R.string.notification_content))
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val serviceTypes =
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            startForeground(AudioConstants.NOTIFICATION_ID, notification, serviceTypes)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                AudioConstants.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(AudioConstants.NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                AudioConstants.NOTIFICATION_CHANNEL_ID,
                getString(com.bted.ahsilence.R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { setShowBadge(false) }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
