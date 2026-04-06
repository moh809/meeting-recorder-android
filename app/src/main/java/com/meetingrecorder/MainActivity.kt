package com.meetingrecorder

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private val PERMISSION_REQUEST_CODE = 100

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        requestPermissions()

        val recordButton = findViewById<Button>(R.id.record_button)
        val statusText = findViewById<TextView>(R.id.status_text)

        updateUI(recordButton, statusText)

        recordButton.setOnClickListener {
            if (!hasPermissions()) {
                requestPermissions()
                return@setOnClickListener
            }

            if (RecorderService.isRecording) {
                val intent = android.content.Intent(this, RecorderService::class.java)
                intent.action = RecorderService.ACTION_STOP
                startService(intent)
                Toast.makeText(this, "Recording saved", Toast.LENGTH_SHORT).show()
            } else {
                val intent = android.content.Intent(this, RecorderService::class.java)
                startForegroundService(intent)
                Toast.makeText(this, "Recording started", Toast.LENGTH_SHORT).show()
            }

            // Delay UI update to let service state change
            recordButton.postDelayed({ updateUI(recordButton, statusText) }, 500)
        }
    }

    override fun onResume() {
        super.onResume()
        val recordButton = findViewById<Button>(R.id.record_button)
        val statusText = findViewById<TextView>(R.id.status_text)
        updateUI(recordButton, statusText)
    }

    private fun updateUI(button: Button, status: TextView) {
        if (RecorderService.isRecording) {
            button.text = "STOP RECORDING"
            button.setBackgroundColor(0xFFE53935.toInt())
            status.text = "Recording in progress..."
        } else {
            button.text = "START RECORDING"
            button.setBackgroundColor(0xFF43A047.toInt())
            status.text = "Tap to record your meeting.\nAdd the widget to your home screen for quick access."
        }
    }

    private fun hasPermissions(): Boolean {
        val mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
        if (mic != PackageManager.PERMISSION_GRANTED) return false

        if (Build.VERSION.SDK_INT >= 33) {
            val notif = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            if (notif != PackageManager.PERMISSION_GRANTED) return false
        }
        return true
    }

    private fun requestPermissions() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), PERMISSION_REQUEST_CODE)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                Toast.makeText(this, "Permissions granted! You're all set.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Microphone permission is required to record.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
