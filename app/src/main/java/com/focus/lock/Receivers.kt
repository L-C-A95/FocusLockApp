package com.focus.lock

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 闹钟总入口：锁机闹钟 / 截止提醒 / 每晚规划检查 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.getStringExtra("type") ?: "lock") {
            "remind" -> {
                if (!Store.switch(c, "remind")) return
                val id = i.getLongExtra("todoId", -1L)
                val t = if (id > 0) Store.todo(c, id) else null
                if (t == null) return
                val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.createNotificationChannel(
                    NotificationChannel("remind", "截止提醒", NotificationManager.IMPORTANCE_DEFAULT)
                )
                val fmt = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
                nm.notify(
                    id.toInt(),
                    NotificationCompat.Builder(c, "remind")
                        .setSmallIcon(R.drawable.ic_launcher)
                        .setContentTitle("截止提醒 · 还剩 5 天")
                        .setContentText("「${t.title}」将于 ${fmt.format(Date(t.end))} 截止")
                        .setAutoCancel(true)
                        .build()
                )
            }

            "plan" -> {
                Store.schedulePlanAlarm(c)
                if (!Store.switch(c, "planning")) return
                val targetDay = Store.dayIndexOf(1) // 22:00 检查 → 目标为明天
                if (!Store.hasPlanForDay(c, targetDay)) {
                    Store.setPlanningLock(c, true)
                    LockService.start(c)
                    PlanningActivity.block(c, targetDay)
                } else {
                    Store.setPlanGateDay(c, targetDay)
                }
            }

            else -> {
                if (!Store.switch(c, "autoLock")) return
                val id = i.getLongExtra("todoId", -1L)
                val t = if (id > 0) Store.todo(c, id) else null
                val end = t?.end ?: (System.currentTimeMillis() + 45 * 60_000)
                Store.setLock(c, end)
                LockService.start(c)
                LockActivity.block(c)
            }
        }
    }
}

/** 开机后恢复：待办闹钟 + 截止提醒 + 规划闹钟 + 守护服务 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        Store.todos(c).forEach {
            if (!it.done) {
                Store.scheduleAlarm(c, it)
                Store.scheduleRemind(c, it)
            }
        }
        Store.schedulePlanAlarm(c)
        LockService.start(c)
    }
}
