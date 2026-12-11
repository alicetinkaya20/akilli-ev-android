package com.akilliev.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.akilliev.app.R
import com.akilliev.app.SmartHomeApp
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Ana ekran widget'ı (Görev J):
 * - Son okunan oda sıcaklığını gösterir
 * - Klima ve Priz için hızlı aç/kapa düğmeleri sunar
 */
class SmartHomeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? SmartHomeApp
                val lastTemp = app?.telemetryRepository?.temperatureSamples?.first()?.lastOrNull()?.temperatureC
                val tempText = lastTemp?.let { "%.1f °C".format(it) } ?: "--.- °C"
                ids.forEach { id ->
                    manager.updateAppWidget(id, buildViews(context, tempText))
                }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val targetType = when (intent.action) {
            ACTION_TOGGLE_AC -> DeviceType.AIR_CONDITIONER
            ACTION_TOGGLE_PLUG -> DeviceType.PLUG
            else -> return
        }
        val app = context.applicationContext as? SmartHomeApp ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val device = app.repository.devices.first().firstOrNull { it.type == targetType } ?: return@launch
                val driver = app.drivers.driverFor(device)
                val current = withTimeoutOrNull(3_000L) { driver.fetchState(device) }
                val nextPower = !(current?.power ?: false)
                withTimeoutOrNull(4_000L) { driver.send(device, DeviceCommand.SetPower(nextPower)) }
                refreshAll(context)
            } finally {
                pending.finish()
            }
        }
    }

    private fun buildViews(context: Context, tempText: String): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_smart_home)
        views.setTextViewText(R.id.widget_temp, tempText)
        views.setOnClickPendingIntent(R.id.widget_btn_ac, actionIntent(context, ACTION_TOGGLE_AC, 4001))
        views.setOnClickPendingIntent(R.id.widget_btn_plug, actionIntent(context, ACTION_TOGGLE_PLUG, 4002))
        return views
    }

    private fun actionIntent(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, SmartHomeWidgetProvider::class.java).apply { this.action = action }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_TOGGLE_AC = "com.akilliev.app.WIDGET_TOGGLE_AC"
        const val ACTION_TOGGLE_PLUG = "com.akilliev.app.WIDGET_TOGGLE_PLUG"

        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SmartHomeWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val intent = Intent(context, SmartHomeWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }
    }
}
