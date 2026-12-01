package com.focus.lock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 待办开始时间到 → 自动进入锁机 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("todoId", -1L)
        val t = if (id > 0) Store.todo(c, id) else null
        val end = t?.end ?: (System.currentTimeMillis() + 45 * 60_000)
        Store.setLock(c, end)
        LockService.start(c)
        LockActivity.block(c)
    }
}

/** 开机后重新注册所有未完成待办的闹钟 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        Store.todos(c).forEach { if (!it.done) Store.scheduleAlarm(c, it) }
    }
}
