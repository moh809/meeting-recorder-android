package com.meetingrecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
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

        private const val SAMPLE_RATE = 44100
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

        var isRecording = false
            private set
        var currentFile: File? = null
            private set
        var recordingStartTime: Long = 0
            private set
    }

    private var audioRecord: AudioRecord? = null
    private var recordingThread: Thread? = null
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
        currentFile = File(outputDir, "meeting_$timestamp.wav")

        // Try audio sources in priority order for call recording
        val audioSources = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )

        val bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)

        var recorder: AudioRecord? = null
        var usedSource = "unknown"

        for (source in audioSources) {
            try {
                val candidate = AudioRecord(source, SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT, bufferSize * 2)
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    recorder = candidate
                    usedSource = when (source) {
                        MediaRecorder.AudioSource.VOICE_COMMUNICATION -> "VOICE_COMMUNICATION"
                        MediaRecorder.AudioSource.VOICE_RECOGNITION -> "VOICE_RECOGNITION"
                        MediaRecorder.AudioSource.MIC -> "MIC"
                        else -> "UNKNOWN"
                    }
                    break
                } else {
                    candidate.release()
                }
            } catch (e: Exception) {
                Log.w(TAG, "AudioSource $source failed: ${e.message}")
            }
        }

        if (recorder == null) {
            Log.e(TAG, "All audio sources failed")
            stopSelf()
            return
        }

        audioRecord = recorder
        Log.i(TAG, "Recording with source: $usedSource")

        try {
            audioRecord!!.startRecording()
            isRecording = true
            recordingStartTime = System.currentTimeMillis()

            // Start recording thread
            recordingThread = Thread {
                writeWavFile(bufferSize)
            }.apply {
                priority = Thread.MAX_PRIORITY
                start()
            }

            val notification = buildNotification("Recording ($usedSource)...")
            startForeground(NOTIFICATION_ID, notification)

            durationTimer = Timer()
            durationTimer?.scheduleAtFixedRate(object : TimerTask() {
                override fun run() {
                    val elapsed = (System.currentTimeMillis() - recordingStartTime) / 1000
                    val minutes = elapsed / 60
                    val seconds = elapsed % 60
                    updateNotification("Recording: %02d:%02d".format(minutes, seconds))
                    updateWidget()
                }
            }, 1000, 1000)

            updateWidget()
            Log.i(TAG, "Recording started: ${currentFile!!.absolutePath}")

        } catch (e: Exception) {
            Log.e(TAG, "Failed to start recording", e)
            audioRecord?.release()
            audioRecord = null
            isRecording = false
            stopSelf()
        }
    }

    private fun writeWavFile(bufferSize: Int) {
        val file = currentFile ?: return
        val buffer = ShortArray(bufferSize)

        try {
            val fos = FileOutputStream(file)

            // Write placeholder WAV header (44 bytes)
            fos.write(ByteArray(44))

            var totalDataSize: Long = 0

            while (isRecording) {
                val read = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                if (read > 0) {
                    // Convert shorts to bytes (little-endian)
                    val byteBuffer = ByteArray(read * 2)
                    for (i in 0 until read) {
                        byteBuffer[i * 2] = (buffer[i].toInt() and 0xFF).toByte()
                        byteBuffer[i * 2 + 1] = (buffer[i].toInt() shr 8 and 0xFF).toByte()
                    }
                    fos.write(byteBuffer)
                    totalDataSize += byteBuffer.size
                }
            }

            fos.close()

            // Go back and write the real WAV header
            writeWavHeader(file, totalDataSize)

            Log.i(TAG, "WAV file written: ${file.absolutePath} (${totalDataSize / 1024} KB)")

        } catch (e: Exception) {
            Log.e(TAG, "Error writing WAV", e)
        }
    }

    private fun writeWavHeader(file: File, dataSize: Long) {
        val raf = RandomAccessFile(file, "rw")
        val totalSize = 36 + dataSize
        val byteRate = SAMPLE_RATE * 1 * 16 / 8  // sampleRate * channels * bitsPerSample / 8
        val blockAlign = 1 * 16 / 8  // channels * bitsPerSample / 8

        raf.seek(0)
        raf.writeBytes("RIFF")
        raf.writeIntLE(totalSize.toInt())
        raf.writeBytes("WAVE")
        raf.writeBytes("fmt ")
        raf.writeIntLE(16)              // chunk size
        raf.writeShortLE(1)             // PCM format
        raf.writeShortLE(1)             // mono
        raf.writeIntLE(SAMPLE_RATE)
        raf.writeIntLE(byteRate)
        raf.writeShortLE(blockAlign)
        raf.writeShortLE(16)            // bits per sample
        raf.writeBytes("data")
        raf.writeIntLE(dataSize.toInt())
        raf.close()
    }

    private fun RandomAccessFile.writeIntLE(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
        write((value shr 16) and 0xFF)
        write((value shr 24) and 0xFF)
    }

    private fun RandomAccessFile.writeShortLE(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
    }

    private fun stopRecording() {
        if (!isRecording) return

        isRecording = false
        durationTimer?.cancel()
        durationTimer = null

        try {
            recordingThread?.join(3000)
        } catch (e: Exception) {
            Log.w(TAG, "Recording thread join interrupted", e)
        }
        recordingThread = null

        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping AudioRecord", e)
        }
        audioRecord = null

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
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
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
            .addAction(Notification.Action.Builder(null, "Stop", stopPendingIntent).build())
            .build()
    }

    private fun updateNotification(text: String) {
        val notification = buildNotification(text)
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun updateWidget() {
        sendBroadcast(Intent(this, RecorderWidget::class.java).apply {
            action = "android.appwidget.action.APPWIDGET_UPDATE"
        })
    }

    override fun onDestroy() {
        if (isRecording) stopRecording()
        super.onDestroy()
    }
}
