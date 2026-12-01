package com.focus.lock

import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.TimePickerDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.widget.ViewFlipper
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var flipper: ViewFlipper
    private lateinit var todoList: ListView
    private lateinit var appList: ListView
    private lateinit var permBox: LinearLayout
    private val tabs = mutableListOf<Button>()

    private var todos: List<Todo> = emptyList()
    private var apps: List<Pair<String, String>> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        flipper = findViewById(R.id.flipper)
        todoList = findViewById(R.id.todoList)
        appList = findViewById(R.id.appList)
        permBox = findViewById(R.id.permBox)

        todoList.adapter = TodoAdapter()
        todoList.setOnItemClickListener { _, _, pos, _ ->
            val t = todos[pos]
            Store.setDone(this, t.id, !t.done)
            refresh()
        }
        todoList.setOnItemLongClickListener { _, _, pos, _ ->
            val t = todos[pos]
            AlertDialog.Builder(this)
                .setTitle("删除待办")
                .setMessage(t.title)
                .setPositiveButton("删除") { _, _ -> Store.removeTodo(this, t.id); refresh() }
                .setNegativeButton("取消", null)
                .show()
            true
        }

        appList.adapter = AppAdapter()
        appList.setOnItemLongClickListener { _, _, pos, _ ->
            val pkg = apps[pos].second
            val isMusic = pkg in Store.musicApps(this)
            AlertDialog.Builder(this)
                .setTitle("音乐类应用")
                .setMessage("标记后：锁机期间该应用退到后台会被立即关闭，防止挂着\"听小说\"刷别的。")
                .setPositiveButton(if (isMusic) "取消标记" else "标记为音乐类") { _, _ ->
                    Store.setMusic(this, pkg, !isMusic)
                    refresh()
                }
                .setNegativeButton("取消", null)
                .show()
            true
        }

        mapOf(
            R.id.btnLock25 to 25,
            R.id.btnLock45 to 45,
            R.id.btnLock90 to 90
        ).forEach { (id, min) ->
            findViewById<Button>(id).setOnClickListener { startLockNow(min) }
        }

        findViewById<Button>(R.id.btnAddTodo).setOnClickListener { showAddTodo() }

        listOf(R.id.tabTodo to 0, R.id.tabApps to 1, R.id.tabPerm to 2).forEach { (id, idx) ->
            val b = findViewById<Button>(id)
            tabs.add(b)
            b.setOnClickListener {
                flipper.displayedChild = idx
                highlight(idx)
            }
        }
        highlight(0)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    // ---------- 数据 ----------
    private fun refresh() {
        todos = Store.todos(this).sortedBy { it.start }
        apps = appEntries()
        (todoList.adapter as BaseAdapter).notifyDataSetChanged()
        (appList.adapter as BaseAdapter).notifyDataSetChanged()
        findViewById<TextView>(R.id.todoEmpty).visibility =
            if (todos.isEmpty()) View.VISIBLE else View.GONE

        val st = Store.stats(this)
        findViewById<TextView>(R.id.statToday).text = "${st.todayMin} 分"
        findViewById<TextView>(R.id.statCnt).text = "${st.todayCnt} 次"
        findViewById<TextView>(R.id.statWeek).text = "${st.weekMin} 分"
        renderPerms()
    }

    private fun appEntries(): List<Pair<String, String>> {
        val pm = packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return try {
            pm.queryIntentActivities(i, 0)
                .filter { it.activityInfo.packageName != packageName }
                .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
                .distinctBy { it.second }
                .sortedBy { it.first }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ---------- 立即锁机 ----------
    private fun startLockNow(min: Int) {
        Store.setLock(this, System.currentTimeMillis() + min * 60_000L)
        LockService.start(this)
        LockActivity.block(this)
    }

    // ---------- 新建待办 ----------
    private fun showAddTodo() {
        var startCal = Calendar.getInstance().apply { add(Calendar.MINUTE, 10) }
        var endCal = (startCal.clone() as Calendar).apply { add(Calendar.MINUTE, 45) }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val et = EditText(this).apply { hint = "任务内容，如：高数第三章习题" }
        val tvStart = TextView(this).apply {
            setPadding(0, dp(12), 0, dp(12))
            setTextColor(Color.parseColor("#2C5F4F"))
        }
        val tvEnd = TextView(this).apply {
            setPadding(0, 0, 0, dp(12))
            setTextColor(Color.parseColor("#2C5F4F"))
        }
        fun upd() {
            tvStart.text = "开始：${fmt(startCal.timeInMillis)}（到点自动锁机）"
            tvEnd.text = "截止：${fmt(endCal.timeInMillis)}"
        }
        upd()
        tvStart.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                startCal.set(Calendar.HOUR_OF_DAY, h)
                startCal.set(Calendar.MINUTE, m)
                upd()
            }, startCal.get(Calendar.HOUR_OF_DAY), startCal.get(Calendar.MINUTE), true).show()
        }
        tvEnd.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                endCal.set(Calendar.HOUR_OF_DAY, h)
                endCal.set(Calendar.MINUTE, m)
                upd()
            }, endCal.get(Calendar.HOUR_OF_DAY), endCal.get(Calendar.MINUTE), true).show()
        }
        box.addView(et)
        box.addView(tvStart)
        box.addView(tvEnd)

        AlertDialog.Builder(this)
            .setTitle("新建待办 · 自动锁机")
            .setView(box)
            .setPositiveButton("保存") { _, _ ->
                if (endCal.timeInMillis <= startCal.timeInMillis) {
                    toast("截止时间需晚于开始时间")
                    return@setPositiveButton
                }
                val title = et.text.toString().trim().ifEmpty { "专注任务" }
                Store.addTodo(this, title, startCal.timeInMillis, endCal.timeInMillis)
                refresh()
                toast("已创建 · 到开始时间自动锁机")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- 待办列表 ----------
    private inner class TodoAdapter : BaseAdapter() {
        override fun getCount() = todos.size
        override fun getItem(p: Int) = todos[p]
        override fun getItemId(p: Int) = todos[p].id
        override fun getView(p: Int, v: View?, parent: ViewGroup): View {
            val view = v ?: layoutInflater.inflate(R.layout.item_todo, parent, false)
            val t = todos[p]
            view.findViewById<TextView>(R.id.tTitle).text = t.title
            view.findViewById<TextView>(R.id.tTime).text = "${fmt(t.start)} – ${fmt(t.end)}"
            val st = view.findViewById<TextView>(R.id.tStatus)
            val now = System.currentTimeMillis()
            when {
                t.done -> {
                    st.text = "已完成"; st.setTextColor(Color.parseColor("#3E8E5A"))
                }
                now >= t.start && now < t.end -> {
                    st.text = "锁机时段"; st.setTextColor(Color.parseColor("#E8833A"))
                }
                now < t.start -> {
                    st.text = "待开始"; st.setTextColor(Color.parseColor("#6E6E68"))
                }
                else -> {
                    st.text = "已过期"; st.setTextColor(Color.parseColor("#D64545"))
                }
            }
            return view
        }
    }

    // ---------- 白名单列表 ----------
    private inner class AppAdapter : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(p: Int) = apps[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, v: View?, parent: ViewGroup): View {
            val view = v ?: layoutInflater.inflate(R.layout.item_app, parent, false)
            val (name, pkg) = apps[p]
            view.findViewById<TextView>(R.id.aName).text = name
            val icon = view.findViewById<ImageView>(R.id.aIcon)
            try {
                icon.setImageDrawable(packageManager.getApplicationIcon(pkg))
            } catch (_: Exception) {
            }
            view.findViewById<TextView>(R.id.aMusic).visibility =
                if (pkg in Store.musicApps(this@MainActivity)) View.VISIBLE else View.GONE

            val sw = view.findViewById<Switch>(R.id.aSwitch)
            sw.setOnCheckedChangeListener(null)
            sw.isChecked = pkg in Store.whitelist(this@MainActivity)
            sw.setOnCheckedChangeListener { _, on ->
                Store.setWhitelisted(this@MainActivity, pkg, on)
            }
            return view
        }
    }

    // ---------- 权限自检 ----------
    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), packageName
            )
        else
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), packageName
            )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun renderPerms() {
        permBox.removeAllViews()

        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = dpm.isAdminActive(ComponentName(this, AdminReceiver::class.java))
        val overlay = Settings.canDrawOverlays(this)
        val pm2 = getSystemService(Context.POWER_SERVICE) as PowerManager
        val battery = pm2.isIgnoringBatteryOptimizations(packageName)
        val usage = hasUsageAccess()

        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val exact = if (Build.VERSION.SDK_INT >= 31) am.canScheduleExactAlarms() else true

        val notif = if (Build.VERSION.SDK_INT >= 33)
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        else true

        permBox.addView(
            permRow("悬浮窗（显示在其他应用上层）", overlay, "去开启") {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        )
        permBox.addView(
            permRow("使用情况访问（监控前后台）", usage, "去开启") {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        )
        permBox.addView(
            permRow("设备管理员（防止卸载绕过）", admin, "去激活") {
                startActivity(
                    Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(
                        DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                        ComponentName(this, AdminReceiver::class.java)
                    )
                )
            }
        )
        permBox.addView(
            permRow("精确闹钟（到点自动锁机）", exact, "去开启") {
                if (Build.VERSION.SDK_INT >= 31) {
                    startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:$packageName")
                        )
                    )
                }
            }
        )
        permBox.addView(
            permRow("电池优化已忽略（后台保活）", battery, "去设置") {
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        )
        permBox.addView(
            permRow("通知（锁机守护通知）", notif, "去开启") {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            }
        )

        val note = TextView(this).apply {
            text = "① 悬浮窗和使用情况访问最关键，缺一个锁机就可能被绕过。\n② 流量按 App 限制需要 VPN 防火墙，属第二阶段功能，当前版本先做锁机核心。"
            textSize = 12f
            setTextColor(Color.parseColor("#6E6E68"))
            setPadding(dp(4), dp(12), dp(4), dp(24))
        }
        permBox.addView(note)
        permBox.addView(textButton("设置解锁密码（提前结束锁机用）") { showSetPin() })
        permBox.addView(textButton("查看逃生记录") { showEscapes() })
    }

    // ---------- 解锁密码 ----------
    private fun showSetPin() {
        val et = EditText(this).apply {
            hint = if (Store.pin(this@MainActivity) == null) "设置 4-6 位数字密码" else "输入新密码（覆盖旧密码）"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("解锁密码")
            .setMessage("用于锁机期间\"提前结束锁机\"的验证。设一个别人猜不到、你自己记得住的数字。")
            .setView(et)
            .setPositiveButton("保存") { _, _ ->
                val p = et.text.toString()
                if (p.length !in 4..6) {
                    toast("密码需 4-6 位")
                    return@setPositiveButton
                }
                Store.setPin(this, p)
                toast("密码已保存")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- 逃生记录 ----------
    private fun showEscapes() {
        val list = Store.escapes(this)
        if (list.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("逃生记录")
                .setMessage("暂无记录。提前结束锁机时会要求填写理由并留痕。")
                .setPositiveButton("好", null)
                .show()
            return
        }
        val sdf = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
        val sb = StringBuilder()
        list.forEach {
            sb.append(sdf.format(Date(it.time))).append("\n")
            sb.append("· ").append(it.title).append("\n")
            sb.append("理由：").append(it.reason)
            if (it.shot) sb.append("（带截图）")
            sb.append("\n\n")
        }
        AlertDialog.Builder(this)
            .setTitle("逃生记录（最近 ${list.size} 次）")
            .setMessage(sb.toString().trim())
            .setPositiveButton("好", null)
            .show()
    }

    private fun textButton(text: String, go: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            setOnClickListener { go() }
        }

    private fun permRow(name: String, ok: Boolean, action: String, go: () -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.WHITE)
            }
        }
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        info.addView(
            TextView(this@MainActivity).apply {
                text = name
                textSize = 15f
                setTextColor(Color.parseColor("#1C1C1A"))
                setTypeface(typeface, Typeface.BOLD)
            }
        )
        info.addView(
            TextView(this@MainActivity).apply {
                text = if (ok) "已开启" else "未开启 · 必需"
                textSize = 12f
                setTextColor(if (ok) Color.parseColor("#3E8E5A") else Color.parseColor("#D64545"))
            }
        )
        box.addView(
            info,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (!ok) {
            box.addView(
                Button(this@MainActivity).apply {
                    text = action
                    setOnClickListener { go() }
                }
            )
        }
        return box
    }

    private fun highlight(idx: Int) {
        tabs.forEachIndexed { i, b ->
            b.setTextColor(
                if (i == idx) Color.parseColor("#2C5F4F") else Color.parseColor("#A8A8A0")
            )
            b.setTypeface(b.typeface, if (i == idx) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun fmt(ms: Long): String =
        SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(ms))

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
