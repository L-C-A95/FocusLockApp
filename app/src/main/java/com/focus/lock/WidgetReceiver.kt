package com.focus.lock

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** 桌面小组件：一键锁机 25/45/90 分钟 */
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
            ids.forEach { id ->
                val rv = RemoteViews(context.packageName, R.layout.widget_layout)
                listOf(25 to R.id.btnW25, 45 to R.id.btnW45, 90 to R.id.btnW90).forEach { (m, vid) ->
                    val i = Intent(context, WidgetReceiver::class.java)
                        .setAction(ACTION_LOCK)
                        .putExtra("minutes", m)
                    rv.setOnClickPendingIntent(
                        vid,
                        PendingIntent.getBroadcast(
                            context, m, i,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }
                manager.updateAppWidget(id, rv)
            }
        }
    }
}
