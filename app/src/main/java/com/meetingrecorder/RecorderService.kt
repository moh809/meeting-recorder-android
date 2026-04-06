package com.meetingrecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Timer
import java.util.TimerTask

class RecorderService : Service() {

    companion object {
        const val TAG = "RecorderService"
        const val CHANNEL_ID = "meeting_recorder_channel"
        const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "com.meetingrecorder.STOP"

        var isRecording = false
            private set
        var currentFile: File? = null
            private set
        var recordingStartTime: Long = 0
            private set
    }

    private var recorder: MediaRecorder? = null
    private var durationTimer: Timer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRecording()
            return START_NOT_STICKY
        }

        startRecording()
        return START_STICKY
    }

    private fun startRecording() {
        if (isRecording) return

        val outputDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "Meeting Recordings/phone"
        )
        outputDir.mkdirs()

        val timestamp = SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(Date())
        currentFile = File(outputDir, "meeting_$timestamp.m4a")

        try {
            recorder = (if (Build.VERSION.SDK_INT >= 31) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128000)
                setAudioSamplingRate(44100)
                setOutputFile(currentFile!!.absolutePath)
                prepare()
                start()
            }

            isRecording = true
            recordingStartTime = System.currentTimeMillis()

            // Show persistent notification
            val notification = buildNotification("Recording meeting...")
            startForeground(NOTIFICATION_ID, notification)

            // Update notification with duration every second
            durationTimer = Timer()
            durationTimer?.scheduleAtFixedRate(object : TimerTask() {
                override fun run() {
                    val elapsed = (System.currentTimeMillis() - recordingStartTime) / 1000
                    val minutes = elapsed / 60
                    val seconds = elapsed % 60
                    val durationText = String.format("%02d:%02d", minutes, seconds)
                    updateNotification("Recording: $durationText")
                    updateWidget()
                }
            }, 1000, 1000)

            updateWidget()
            Log.i(TAG, "Recording started: ${currentFile!!.absolutePath}")

        } catch (e: Exception) {
            Log.e(TAG, "Failed to start recording", e)
            isRecording = false
            stopSelf()
        }
    }

    private fun stopRecording() {
        if (!isRecording) return

        durationTimer?.cancel()
        durationTimer = null

        try {
            recorder?.apply {
                stop()
                release()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping recorder", e)
        }

        recorder = null
        isRecording = false

        Log.i(TAG, "Recording saved: ${currentFile?.absolutePath}")

        updateWidget()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Meeting Recorder",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows when a meeting is being recorded"
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val stopIntent = Intent(this, RecorderService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Meeting Recorder")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    null, "Stop", stopPendingIntent
                ).build()
            )
            .build()
    }

    private fun updateNotification(text: String) {
        val notification = buildNotification(text)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun updateWidget() {
        val intent = Intent(this, RecorderWidget::class.java).apply {
            action = "android.appwidget.action.APPWIDGET_UPDATE"
        }
        sendBroadcast(intent)
    }

    override fun onDestroy() {
        if (isRecording) stopRecording()
        super.onDestroy()
    }
}
