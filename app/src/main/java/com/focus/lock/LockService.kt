package com.focus.lock

import android.app.Service
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat

class LockService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private lateinit var usm: UsageStatsManager

    // UsageEvents 事件值：MOVE_TO_FOREGROUND/ACTIVITY_RESUMED = 1，MOVE_TO_BACKGROUND/ACTIVITY_PAUSED = 2
    private val EV_FG = 1
    private val EV_BG = 2

    override fun onCreate() {
        super.onCreate()
        usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Store.lockEnd(this) <= System.currentTimeMillis() &&
            !Store.planningLock(this) && !Store.rulesActive(this)
        ) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(1, buildNotification())
        if (!running) {
            running = true
            handler.post(::tick)
        }
        return START_STICKY
    }

    private fun buildNotification(): android.app.Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("lock", "锁机守护", NotificationManager.IMPORTANCE_LOW)
        )
        val locking = Store.lockEnd(this) > System.currentTimeMillis()
        val title = if (locking) "锁机进行中" else "专注守护运行中"
        val text = if (locking) "非白名单应用已冻结 · 点按回到锁屏" else "时段禁用与规划提醒生效中"
        return NotificationCompat.Builder(this, "lock")
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(lockPendingIntent())
            .setSmallIcon(R.drawable.ic_launcher)
            .setOngoing(true)
            .build()
    }

    private fun lockPendingIntent(): android.app.PendingIntent {
        val i = Intent(this, LockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return android.app.PendingIntent.getActivity(
            this, 0, i,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun tick() {
        if (!running) return
        val now = System.currentTimeMillis()
        val locking = now < Store.lockEnd(this)
        val planning = Store.planningLock(this)
        val hasRules = Store.rulesActive(this)
        if (!locking && !planning && !hasRules) {
            stopSelf()
            return
        }
        if (Store.lockEnd(this) in 1 until now) {
            LockActivity.finishLock(this)
            Toast.makeText(this, "锁机完成", Toast.LENGTH_SHORT).show()
            if (!planning && !hasRules) {
                stopSelf()
                return
            }
        }

        val ev = usm.queryEvents(now - 2500, now)
        var fg: String? = null
        val pausedMusic = mutableSetOf<String>()
        val music = Store.musicApps(this)
        val e = UsageEvents.Event()

        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            val p = e.packageName ?: continue
            if (e.eventType == EV_FG) fg = p
            if (e.eventType == EV_BG && p in music) pausedMusic.add(p)
        }

        val wl = Store.whitelist(this)
        val launcherPkgs = launchers()
        val lockingNow = System.currentTimeMillis() < Store.lockEnd(this)

        // 1) 音乐/听书类白名单应用退到后台 → 立即关闭后台并拉回锁屏
        if (Store.switch(this, "killMusic")) {
            pausedMusic.forEach {
                (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
                    .killBackgroundProcesses(it)
                LockActivity.block(this)
            }
        }

        // 1.5) 规划窗口自检：22:00–24:00 查明天、0:00–5:00 查当天，没写计划立即锁
        if (!lockingNow && !planning && fg != packageName && fg != "com.android.systemui") {
            val target = Store.planTargetDay(this)
            if (target != null) {
                if (Store.hasPlanForDay(this, target)) {
                    Store.setPlanGateDay(this, target)
                } else {
                    Store.setPlanningLock(this, true)
                    PlanningActivity.block(this, target)
                }
            }
        }

        // 2) 强制规划模式：计划没写完 → 拉回规划页（锁机优先）
        if (!lockingNow && planning && fg != packageName && fg != "com.android.systemui") {
            PlanningActivity.block(this)
        }

        // 3) 时段禁用：命中规则的应用直接禁用（非锁机、非规划状态）
        if (hasRules && !lockingNow && !planning && fg != null && fg != packageName &&
            fg != "com.android.systemui"
        ) {
            val rule = Store.ruleFor(this, fg)
            if (rule != null && Store.ruleActiveNow(rule)) {
                val i2 = Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    .putExtra("blocked", rule.appLabel)
                startActivity(i2)
                (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
                    .killBackgroundProcesses(fg)
            }
        }

        // 4) 锁机中：前台出现非白名单应用（含桌面）→ 拉回锁屏 + 杀其后台
        if (fg != null && fg != packageName && fg != "com.android.systemui" &&
            fg !in wl && fg !in launcherPkgs
        ) {
            LockActivity.block(this)
            (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
                .killBackgroundProcesses(fg)
        }

        handler.postDelayed(::tick, 1000)
    }

    private fun launchers(): Set<String> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return try {
            packageManager.queryIntentActivities(i, 0)
                .map { it.activityInfo.packageName }
                .toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun start(c: Context) {
            try {
                c.startForegroundService(Intent(c, LockService::class.java))
            } catch (_: ActivityNotFoundException) {
            } catch (_: IllegalStateException) {
            }
        }

        fun stop(c: Context) {
            c.stopService(Intent(c, LockService::class.java))
        }
    }
}
