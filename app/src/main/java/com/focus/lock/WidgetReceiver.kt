package com.focus.lock

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** 桌面小组件：一键锁机（按钮时长可在 App「设置」里配置） */
class WidgetReceiver : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        pushAll(context, manager, ids)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val min = intent.getIntExtra("minutes", 0)
        if (min > 0) {
            Store.setLock(context, System.currentTimeMillis() + min * 60_000L)
            LockService.start(context)
            LockActivity.block(context)
        }
    }

    companion object {
        const val ACTION_LOCK = "com.focus.lock.WIDGET_LOCK"

        fun pushAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val mins = Store.widgetDurations(context).take(4)
            ids.forEach { id ->
                val rv = RemoteViews(context.packageName, R.layout.widget_layout)
                rv.removeAllViews(R.id.widgetBtnRow)
                mins.forEach { m ->
                    val btn = RemoteViews(context.packageName, R.layout.item_widget_btn)
                    btn.setTextViewText(R.id.btnWidgetLabel, "${m}分")
                    val i = Intent(context, WidgetReceiver::class.java)
                        .setAction(ACTION_LOCK)
                        .putExtra("minutes", m)
                    btn.setOnClickPendingIntent(
                        R.id.btnWidgetLabel,
                        PendingIntent.getBroadcast(
                            context, m, i,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                    rv.addView(R.id.widgetBtnRow, btn)
                }
                manager.updateAppWidget(id, rv)
            }
        }
    }
}
