package com.meetingrecorder

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class RecorderWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // Refresh all widgets when we get any broadcast
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, RecorderWidget::class.java))
        for (id in ids) {
            updateWidget(context, manager, id)
        }
    }

    companion object {
        fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_layout)

            // Set up click intent
            val toggleIntent = Intent(context, WidgetClickReceiver::class.java).apply {
                action = "com.meetingrecorder.TOGGLE_RECORDING"
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, 0, toggleIntent, PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_button, pendingIntent)

            if (RecorderService.isRecording) {
                val elapsed = (System.currentTimeMillis() - RecorderService.recordingStartTime) / 1000
                val minutes = elapsed / 60
                val seconds = elapsed % 60
                val duration = String.format("%02d:%02d", minutes, seconds)

                views.setTextViewText(R.id.widget_button, "STOP")
                views.setTextViewText(R.id.widget_status, "Recording: $duration")
                views.setInt(R.id.widget_button, "setBackgroundColor", 0xFFE53935.toInt()) // Red
            } else {
                views.setTextViewText(R.id.widget_button, "REC")
                views.setTextViewText(R.id.widget_status, "Tap to record")
                views.setInt(R.id.widget_button, "setBackgroundColor", 0xFF43A047.toInt()) // Green
            }

            manager.updateAppWidget(widgetId, views)
        }
    }
}
