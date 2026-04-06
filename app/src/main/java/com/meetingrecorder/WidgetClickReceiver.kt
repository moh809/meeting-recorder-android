package com.meetingrecorder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat

class WidgetClickReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.meetingrecorder.TOGGLE_RECORDING") return

        // Check microphone permission
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(context, "Open the app first to grant microphone permission", Toast.LENGTH_LONG).show()
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(launchIntent)
            return
        }

        if (RecorderService.isRecording) {
            // Stop recording
            val serviceIntent = Intent(context, RecorderService::class.java).apply {
                action = RecorderService.ACTION_STOP
            }
            context.startService(serviceIntent)
            Toast.makeText(context, "Recording saved", Toast.LENGTH_SHORT).show()
        } else {
            // Start recording
            val serviceIntent = Intent(context, RecorderService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
            Toast.makeText(context, "Recording started", Toast.LENGTH_SHORT).show()
        }
    }
}
