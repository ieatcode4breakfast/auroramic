package com.auroramic.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service carrying the microphone type while a clip is captured.
 * It only owns the lifetime/notification; AudioCapture does the actual work.
 */
class RecorderService : Service() {

    private var captureStarted = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A service launched with startForegroundService() must call startForeground()
        // before it stops, or Android crashes the app. So enter the foreground first,
        // and only then honour a stop/cancel that arrived while the start was pending.
        val wasPending = startPending
        startPending = false
        try {
            startForeground(NOTIFICATION_ID, buildNotification())
        } catch (t: Throwable) {
            Log.w(TAG, "Could not enter foreground: ${t.javaClass.simpleName}")
            stopRequested = false
            if (wasPending) DictationController.onCaptureFailed("Mic unavailable")
            stopSelf()
            return START_NOT_STICKY
        }

        // The overlay tap may already have been cancelled/stopped by the time the
        // service is created; never open the mic for a session that is over.
        if (
            intent?.action != ACTION_START ||
            stopRequested ||
            DictationController.state != DictationController.State.RECORDING
        ) {
            stopRequested = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            DictationController.onCaptureFailed("Mic permission needed")
            stopSelf()
            return START_NOT_STICKY
        }

        if (!AudioCapture.start()) {
            DictationController.onCaptureFailed(AudioCapture.failure ?: "Mic unavailable")
            stopSelf()
            return START_NOT_STICKY
        }

        captureStarted = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        // Safety net: if the system tears us down mid-recording, release the mic
        // off the main thread (AudioRecord teardown can block briefly).
        if (captureStarted && AudioCapture.isRecording) {
            Thread({ AudioCapture.cancel() }, "aurorawhisper-service-stop").start()
        }
        captureStarted = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(getString(R.string.recording_notification_title))
            .setContentText(getString(R.string.recording_notification_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.recording_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "AuroraWhisper"
        private const val CHANNEL_ID = "recording"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_START = "com.auroramic.android.action.START_RECORDING"

        // Main-thread only (controller and service callbacks both run there).
        private var startPending = false
        private var stopRequested = false

        fun start(context: Context): Boolean = try {
            stopRequested = false
            startPending = true
            ContextCompat.startForegroundService(
                context,
                Intent(context, RecorderService::class.java).setAction(ACTION_START),
            )
            true
        } catch (t: Throwable) {
            startPending = false
            Log.w(TAG, "Could not start recorder service: ${t.javaClass.simpleName}")
            false
        }

        fun stop(context: Context) {
            if (startPending) {
                // onStartCommand hasn't run yet: stopping now would crash the app
                // (startForeground never called). Let it stop itself right after.
                stopRequested = true
                return
            }
            try {
                context.stopService(Intent(context, RecorderService::class.java))
            } catch (t: Throwable) {
                // Service already gone.
            }
        }
    }
}
