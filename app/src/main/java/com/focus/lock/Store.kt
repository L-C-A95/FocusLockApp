package com.focus.lock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class Todo(
    val id: Long,
    val title: String,
    val start: Long,
    val end: Long,
    val done: Boolean = false
)

object Store {
    private const val PREF = "focus_lock"
    private const val KEY_TODOS = "todos"
    private const val KEY_WL = "whitelist"
    private const val KEY_MUSIC = "music"
    private const val KEY_LOCK_END = "lock_end"

    private fun pref(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    // ---------- 待办 ----------
    fun todos(c: Context): MutableList<Todo> {
        val arr = JSONArray(pref(c).getString(KEY_TODOS, "[]") ?: "[]")
        val list = mutableListOf<Todo>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                Todo(
                    o.getLong("id"),
                    o.getString("title"),
                    o.getLong("start"),
                    o.getLong("end"),
                    o.getBoolean("done")
                )
            )
        }
        return list
    }

    private fun saveTodos(c: Context, list: List<Todo>) {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("start", t.start)
                    put("end", t.end)
                    put("done", t.done)
                }
            )
        }
        pref(c).edit().putString(KEY_TODOS, arr.toString()).apply()
    }

    fun addTodo(c: Context, title: String, start: Long, end: Long): Todo {
        val t = Todo(System.currentTimeMillis(), title, start, end)
        val list = todos(c)
        list.add(t)
        saveTodos(c, list)
        scheduleAlarm(c, t)
        scheduleRemind(c, t)
        return t
    }

    fun setDone(c: Context, id: Long, done: Boolean) {
        saveTodos(c, todos(c).map { if (it.id == id) it.copy(done = done) else it })
    }

    fun removeTodo(c: Context, id: Long) {
        saveTodos(c, todos(c).filter { it.id != id })
        cancelAlarm(c, id)
        cancelRemind(c, id)
    }

    fun todo(c: Context, id: Long): Todo? = todos(c).find { it.id == id }

    // ---------- 闹钟：到开始时间自动锁机 ----------
    fun scheduleAlarm(c: Context, t: Todo) {
        if (t.start <= System.currentTimeMillis() || t.done) return
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = alarmPi(c, t.id)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.start, pi)
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.start, pi)
        }
    }

    fun cancelAlarm(c: Context, id: Long) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(alarmPi(c, id))
    }

    private fun alarmPi(c: Context, id: Long): PendingIntent {
        val it = Intent(c, AlarmReceiver::class.java).putExtra("todoId", id)
        return PendingIntent.getBroadcast(
            c, id.toInt(), it,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // ---------- 截止前 5 天提醒 ----------
    fun scheduleRemind(c: Context, t: Todo) {
        if (!switch(c, "remind")) return
        val cal = Calendar.getInstance()
        cal.timeInMillis = t.end - 5L * 86_400_000
        cal.set(Calendar.HOUR_OF_DAY, 9)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (cal.timeInMillis <= System.currentTimeMillis()) return
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val it = Intent(c, AlarmReceiver::class.java)
            .putExtra("type", "remind")
            .putExtra("todoId", t.id)
        val pi = PendingIntent.getBroadcast(
            c, (t.id % 1_000_000).toInt() + 1_000_000, it,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

    fun cancelRemind(c: Context, id: Long) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val it = Intent(c, AlarmReceiver::class.java).putExtra("type", "remind")
        am.cancel(
            PendingIntent.getBroadcast(
                c, (id % 1_000_000).toInt() + 1_000_000, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
    }

    // ---------- 强制规划：22:00–24:00 查明天，0:00–5:00 查当天 ----------
    fun schedulePlanAlarm(c: Context) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 22)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val it = Intent(c, AlarmReceiver::class.java).putExtra("type", "plan")
        val pi = PendingIntent.getBroadcast(
            c, 7, it,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

    /** 本地某一天的日索引（当地零点的毫秒数 / 86400000），用于规划闸门去重 */
    fun dayIndexOf(offsetDays: Int, base: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = base
        cal.add(Calendar.DAY_OF_YEAR, offsetDays)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis / 86_400_000
    }

    /** 某一天（日索引）是否已有未完成的计划 */
    fun hasPlanForDay(c: Context, day: Long): Boolean {
        val t0 = day * 86_400_000
        val t1 = t0 + 86_400_000
        return todos(c).any { !it.done && it.start >= t0 && it.start < t1 }
    }

    fun tomorrowHasPlan(c: Context): Boolean = hasPlanForDay(c, dayIndexOf(1))

    /** 规划闸门：记录"哪一天的计划已确认过"，避免重复触发 */
    fun planGateDay(c: Context): Long = pref(c).getLong("plan_gate_day", -1)

    fun setPlanGateDay(c: Context, day: Long) {
        pref(c).edit().putLong("plan_gate_day", day).apply()
    }

    /**
     * 当前是否处于"必须规划"窗口。
     * 22:00–24:00 → 目标为明天；0:00–5:00 → 目标为当天（防止当天懈怠）。
     * 返回目标日的日索引；null = 不在窗口内 / 开关关闭 / 该日已满足。
     */
    fun planTargetDay(c: Context): Long? {
        if (!switch(c, "planning")) return null
        val now = Calendar.getInstance()
        val offset = when (now.get(Calendar.HOUR_OF_DAY)) {
            in 22..23 -> 1
            in 0..4 -> 0
            else -> return null
        }
        val day = dayIndexOf(offset)
        if (planGateDay(c) == day) return null
        return day
    }

    fun planningLock(c: Context): Boolean = pref(c).getBoolean("planning_lock", false)

    fun setPlanningLock(c: Context, on: Boolean) {
        pref(c).edit().putBoolean("planning_lock", on).apply()
    }

    // ---------- 功能开关 ----------
    /** 可选开关：autoLock / killMusic / timeRules / planning / remind / escape */
    fun switch(c: Context, key: String, def: Boolean = true): Boolean =
        pref(c).getBoolean("sw_$key", def)

    fun setSwitch(c: Context, key: String, on: Boolean) {
        pref(c).edit().putBoolean("sw_$key", on).apply()
    }

    /** 时段禁用是否生效（有规则且开关打开） */
    fun rulesActive(c: Context): Boolean =
        switch(c, "timeRules") && rules(c).isNotEmpty()

    // ---------- 时段禁用规则 ----------
    data class TimeRule(
        val id: Long,
        val pkg: String,
        val appLabel: String,
        val startMin: Int,
        val endMin: Int
    )

    fun rules(c: Context): MutableList<TimeRule> {
        val arr = JSONArray(pref(c).getString("rules", "[]") ?: "[]")
        val list = mutableListOf<TimeRule>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                TimeRule(
                    o.getLong("id"), o.getString("pkg"), o.getString("label"),
                    o.getInt("s"), o.getInt("e")
                )
            )
        }
        return list
    }

    private fun saveRules(c: Context, list: List<TimeRule>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id); put("pkg", r.pkg); put("label", r.appLabel)
                put("s", r.startMin); put("e", r.endMin)
            })
        }
        pref(c).edit().putString("rules", arr.toString()).apply()
    }

    fun addRule(c: Context, pkg: String, label: String, startMin: Int, endMin: Int): TimeRule {
        val r = TimeRule(System.currentTimeMillis(), pkg, label, startMin, endMin)
        val list = rules(c); list.add(r); saveRules(c, list)
        return r
    }

    fun removeRule(c: Context, id: Long) {
        saveRules(c, rules(c).filter { it.id != id })
    }

    fun updateRule(c: Context, id: Long, startMin: Int, endMin: Int) {
        saveRules(
            c,
            rules(c).map {
                if (it.id == id) it.copy(startMin = startMin, endMin = endMin) else it
            }
        )
    }

    fun ruleFor(c: Context, pkg: String): TimeRule? =
        rules(c).find { it.pkg == pkg }

    fun ruleActiveNow(r: TimeRule): Boolean {
        val now = Calendar.getInstance()
        val cur = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        return if (r.startMin <= r.endMin) {
            cur in r.startMin..r.endMin
        } else {
            cur >= r.startMin || cur <= r.endMin
        }
    }

    // ---------- 白名单 ----------
    fun whitelist(c: Context): MutableSet<String> =
        (pref(c).getStringSet(KEY_WL, emptySet()) ?: emptySet()).toMutableSet()

    fun setWhitelisted(c: Context, pkg: String, on: Boolean) {
        val s = whitelist(c)
        if (on) s.add(pkg) else s.remove(pkg)
        pref(c).edit().putStringSet(KEY_WL, s).apply()
    }

    // ---------- 音乐类应用（退后台即关闭） ----------
    fun musicApps(c: Context): MutableSet<String> =
        (pref(c).getStringSet(KEY_MUSIC, emptySet()) ?: emptySet()).toMutableSet()

    fun setMusic(c: Context, pkg: String, on: Boolean) {
        val s = musicApps(c)
        if (on) s.add(pkg) else s.remove(pkg)
        pref(c).edit().putStringSet(KEY_MUSIC, s).apply()
    }

    // ---------- 锁机状态 ----------
    fun lockEnd(c: Context): Long = pref(c).getLong(KEY_LOCK_END, 0)

    fun lockStart(c: Context): Long = pref(c).getLong("lock_start", 0)

    fun setLock(c: Context, end: Long) {
        val e = pref(c).edit().putLong(KEY_LOCK_END, end)
        if (end > System.currentTimeMillis() && lockEnd(c) <= System.currentTimeMillis()) {
            e.putLong("lock_start", System.currentTimeMillis())
        }
        e.apply()
    }

    // ---------- 专注统计 ----------
    fun recordSession(c: Context, minutes: Int) {
        val arr = JSONArray(pref(c).getString("sessions", "[]") ?: "[]")
        arr.put(JSONObject().apply {
            put("end", System.currentTimeMillis())
            put("min", minutes)
        })
        val trimmed = JSONArray()
        val from = maxOf(0, arr.length() - 300)
        for (i in from until arr.length()) trimmed.put(arr.get(i))
        pref(c).edit().putString("sessions", trimmed.toString()).apply()
    }

    data class Stats(val todayMin: Int, val todayCnt: Int, val weekMin: Int, val weekCnt: Int)

    fun stats(c: Context): Stats {
        val arr = JSONArray(pref(c).getString("sessions", "[]") ?: "[]")
        val cal = Calendar.getInstance()
        fun dayStart(offsetDays: Int): Long {
            val c2 = (cal.clone() as Calendar)
            c2.add(Calendar.DAY_OF_YEAR, offsetDays)
            c2.set(Calendar.HOUR_OF_DAY, 0)
            c2.set(Calendar.MINUTE, 0)
            c2.set(Calendar.SECOND, 0)
            c2.set(Calendar.MILLISECOND, 0)
            return c2.timeInMillis
        }
        val today0 = dayStart(0)
        val week0 = dayStart(-6)
        var tm = 0; var tc = 0; var wm = 0; var wc = 0
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val end = o.getLong("end")
            val m = o.getInt("min")
            if (end >= week0) {
                wm += m; wc++
                if (end >= today0) { tm += m; tc++ }
            }
        }
        return Stats(tm, tc, wm, wc)
    }

    // ---------- 解锁密码（提前结束锁机用） ----------
    fun sha256(s: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun pin(c: Context): String? =
        pref(c).getString("pin", null)?.takeIf { it.isNotEmpty() }

    fun setPin(c: Context, raw: String) {
        pref(c).edit().putString("pin", sha256(raw)).apply()
    }

    fun checkPin(c: Context, raw: String): Boolean = pin(c) == sha256(raw)

    // ---------- 逃生记录 ----------
    data class Escape(val time: Long, val title: String, val reason: String, val shot: Boolean)

    private fun escapeJson(e: Escape): JSONObject = JSONObject().apply {
        put("time", e.time)
        put("title", e.title)
        put("reason", e.reason)
        put("shot", e.shot)
    }

    fun escapes(c: Context): List<Escape> {
        val arr = JSONArray(pref(c).getString("escapes", "[]") ?: "[]")
        val list = mutableListOf<Escape>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                Escape(
                    o.getLong("time"),
                    o.getString("title"),
                    o.getString("reason"),
                    o.getBoolean("shot")
                )
            )
        }
        return list
    }

    fun addEscape(c: Context, e: Escape) {
        val arr = JSONArray()
        arr.put(escapeJson(e))
        escapes(c).take(49).forEach { arr.put(escapeJson(it)) }
        pref(c).edit().putString("escapes", arr.toString()).apply()
    }

    // ---------- 小组件配置 ----------
    fun widgetDurations(c: Context): List<Int> {
        val s = pref(c).getString("widget_mins", null) ?: return listOf(25, 45, 90)
        val list = s.split(",").mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..600 }.distinct()
        return list.ifEmpty { listOf(25, 45, 90) }
    }

    fun setWidgetDurations(c: Context, mins: List<Int>) {
        pref(c).edit().putString("widget_mins", mins.joinToString(",")).apply()
    }

    // ---------- 专注统计扩展 ----------
    private fun dayStartMs(c: Context, offsetDays: Int, base: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = base
        cal.add(Calendar.DAY_OF_YEAR, offsetDays)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /** 最近 7 天专注分钟数，index 0 = 6 天前，index 6 = 今天 */
    fun weeklyBars(c: Context): List<Int> {
        val arr = JSONArray(pref(c).getString("sessions", "[]") ?: "[]")
        val res = IntArray(7)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val end = o.getLong("end")
            val m = o.getInt("min")
            for (k in 0..6) {
                val d0 = dayStartMs(c, k - 6)
                if (end >= d0 && end < d0 + 86_400_000L) {
                    res[k] += m
                    break
                }
            }
        }
        return res.toList()
    }

    /** 连续专注天数（今天有记录从今天数，否则从昨天数） */
    fun streak(c: Context): Int {
        val arr = JSONArray(pref(c).getString("sessions", "[]") ?: "[]")
        val days = HashSet<Long>()
        for (i in 0 until arr.length()) {
            days.add(dayStartMs(c, 0, arr.getJSONObject(i).getLong("end")))
        }
        val today = dayStartMs(c, 0)
        var offset = when {
            days.contains(today) -> 0
            days.contains(today - 86_400_000L) -> 1
            else -> return 0
        }
        var s = 0
        while (days.contains(dayStartMs(c, 0, System.currentTimeMillis() - offset * 86_400_000L))) {
            s++
            offset++
        }
        return s
    }

    // ---------- 屏幕使用统计（需"使用情况访问"权限） ----------
    data class AppUsage(val label: String, val pkg: String, val minutes: Long)

    /** 返回 (今日屏幕前台总分钟数, 各 App 使用分钟数 Top10) */
    fun todayScreen(c: Context): Pair<Long, List<AppUsage>> {
        return try {
            val usm = c.getSystemService(Context.USAGE_STATS_SERVICE)
                as android.app.usage.UsageStatsManager
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(
                android.app.usage.UsageStatsManager.INTERVAL_DAILY,
                cal.timeInMillis, now
            ) ?: return 0L to emptyList()
            val map = HashMap<String, Long>()
            var total = 0L
            for (s in stats) {
                val t = s.totalTimeInForeground
                if (t > 0) {
                    map[s.packageName] = (map[s.packageName] ?: 0L) + t
                    total += t
                }
            }
            val pm = c.packageManager
            val list = map.entries
                .filter { it.key != c.packageName }
                .sortedByDescending { it.value }
                .take(10)
                .map {
                    AppUsage(
                        try {
                            pm.getApplicationLabel(pm.getApplicationInfo(it.key, 0)).toString()
                        } catch (_: Exception) {
                            it.key
                        },
                        it.key, it.value / 60000L
                    )
                }
                .filter { it.minutes > 0 }
            total / 60000L to list
        } catch (_: Exception) {
            0L to emptyList()
        }
    }
}
