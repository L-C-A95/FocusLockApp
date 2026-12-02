package com.focus.lock

import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.DatePickerDialog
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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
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
    private lateinit var todoBox: LinearLayout
    private lateinit var permBox: LinearLayout
    private val tabs = mutableListOf<Button>()
    private val monthCal: Calendar = Calendar.getInstance()
    private var selectedDay: Calendar = Calendar.getInstance()
    private var calShowAll = true

    private var todos: List<Todo> = emptyList()
    private var apps: List<Pair<String, String>> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        flipper = findViewById(R.id.flipper)
        todoBox = findViewById(R.id.todoBox)
        permBox = findViewById(R.id.permBox)

        mapOf(
            R.id.btnLock25 to 25,
            R.id.btnLock45 to 45,
            R.id.btnLock90 to 90
        ).forEach { (id, min) ->
            findViewById<Button>(id).setOnClickListener { startLockNow(min) }
        }
        findViewById<Button>(R.id.btnLockCustom).setOnClickListener { showCustomLock() }
        findViewById<Button>(R.id.btnAddTodo).setOnClickListener { showAddTodo() }
        findViewById<Button>(R.id.btnWidgetEdit).setOnClickListener { showWidgetConfig() }
        findViewById<Button>(R.id.btnWidgetPin).setOnClickListener { pinWidget() }
        findViewById<Button>(R.id.btnCalPrev).setOnClickListener {
            monthCal.add(Calendar.MONTH, -1); buildCalendar()
        }
        findViewById<Button>(R.id.btnCalNext).setOnClickListener {
            monthCal.add(Calendar.MONTH, 1); buildCalendar()
        }
        findViewById<Button>(R.id.btnCalBack).setOnClickListener {
            flipper.displayedChild = 0
            highlight(0)
        }

        listOf(R.id.tabFunc to 0, R.id.tabStats to 1, R.id.tabSet to 2).forEach { (id, idx) ->
            val b = findViewById<Button>(id)
            tabs.add(b)
            b.setOnClickListener {
                flipper.displayedChild = idx
                highlight(idx)
            }
        }
        highlight(0)
        Store.schedulePlanAlarm(this)
        intent?.getStringExtra("blocked")?.let { showBlocked(it) }
        refresh()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.getStringExtra("blocked")?.let { showBlocked(it) }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    // ---------- 数据 ----------
    private fun refresh() {
        todos = Store.todos(this).sortedBy { it.start }
        apps = appEntries()
        findViewById<TextView>(R.id.todoEmpty).visibility =
            if (todos.isEmpty()) View.VISIBLE else View.GONE
        renderHero()
        renderTodos()
        renderFuncs()
        renderStats()
        renderWidgetInfo()
        renderSettings()
        renderPerms()
        buildCalendar()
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

    // ---------- hero ----------
    private fun renderHero() {
        val st = Store.stats(this)
        findViewById<TextView>(R.id.statToday).text = "${st.todayMin} 分"
        findViewById<TextView>(R.id.statCnt).text = "${st.todayCnt} 次"
        findViewById<TextView>(R.id.statWeek).text = "${st.weekMin} 分"
        val streak = Store.streak(this)
        val tv = findViewById<TextView>(R.id.tvStreak)
        if (streak > 0) {
            tv.text = "🔥 连续专注 $streak 天"
            tv.visibility = View.VISIBLE
        } else {
            tv.visibility = View.GONE
        }
    }

    // ---------- 立即锁机 ----------
    private fun startLockNow(min: Int) {
        if (!Settings.canDrawOverlays(this) || !hasUsageAccess()) {
            Toast.makeText(
                this,
                "悬浮窗 / 使用情况访问权限未开，锁机可能被切后台绕过，请先在设置页开启",
                Toast.LENGTH_LONG
            ).show()
        }
        Store.setLock(this, System.currentTimeMillis() + min * 60_000L)
        LockService.start(this)
        LockActivity.block(this)
    }

    private fun showCustomLock() {
        val et = EditText(this).apply {
            hint = "锁机分钟数（1–600）"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        // 快捷预设 chips
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(4))
        }
        listOf(30, 60, 120).forEach { m ->
            chips.addView(
                TextView(this).apply {
                    text = "${m} 分钟"
                    textSize = 13f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#2C5F4F"))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(Color.parseColor("#E4EFEA"))
                    }
                    setPadding(dp(14), dp(6), dp(14), dp(6))
                    setOnClickListener {
                        et.setText(m.toString())
                        et.setSelection(et.text.length)
                    }
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, dp(8), 0) }
            )
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        box.addView(et)
        box.addView(chips)
        AlertDialog.Builder(this)
            .setTitle("自定义锁机时长")
            .setMessage("别跟自己讨价还价。选一个时长，时间没到手机就锁着——想自律但管不住自己，这正是规矩存在的意义。")
            .setView(box)
            .setPositiveButton("开始锁机") { _, _ ->
                val m = et.text.toString().toIntOrNull() ?: 0
                if (m !in 1..600) {
                    toast("请输入 1–600 的分钟数")
                } else {
                    startLockNow(m)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- 待办（手动渲染卡片） ----------
    private fun renderTodos() {
        todoBox.removeAllViews()
        todos.forEach { t ->
            val card = layoutInflater.inflate(R.layout.item_todo, todoBox, false)
            card.findViewById<TextView>(R.id.tTitle).text = t.title
            card.findViewById<TextView>(R.id.tTime).text = "${fmt(t.start)} – ${fmt(t.end)}"
            val st = card.findViewById<TextView>(R.id.tStatus)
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
            card.setOnClickListener {
                Store.setDone(this, t.id, !t.done)
                refresh()
            }
            card.setOnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle("删除待办")
                    .setMessage(t.title)
                    .setPositiveButton("删除") { _, _ -> Store.removeTodo(this, t.id); refresh() }
                    .setNegativeButton("取消", null)
                    .show()
                true
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, dp(6), 0, 0)
            todoBox.addView(card, lp)
        }
    }

    // ---------- 功能区 ----------
    /** 即用功能：绑定待办，打开即用（开关内联在卡片上） */
    private fun renderFuncs() {
        val quick = findViewById<LinearLayout>(R.id.funcQuick)
        quick.removeAllViews()
        quickFuncRow(quick, "⏰", "到点自动锁机", "autoLock", "待办开始时间一到，自动进入全屏锁机")
        quickFuncRow(quick, "🔔", "截止提醒", "remind", "截止日期前 5 天上午 9:00 推送提醒")
        quickFuncRow(quick, "📝", "强制规划", "planning", "每晚 22:00 查明天的计划，0:00–5:00 查当天的计划")
        quickFuncRow(quick, "🎧", "音乐类退后台即关", "killMusic", "锁机期间音乐/听书类应用退到后台立即关闭")

        val custom = findViewById<LinearLayout>(R.id.funcCustom)
        custom.removeAllViews()

        val wlCnt = Store.whitelist(this).size
        customCard(
            custom, "📋", "白名单",
            if (wlCnt == 0) "还没有选择 · 锁机期间只保留白名单里的 App"
            else "已选 $wlCnt 个应用 · 长按条目可标记音乐类"
        ) { showWhitelistDialog() }

        val rulesOn = Store.switch(this, "timeRules")
        val rules = Store.rules(this)
        val activeCnt = rules.count { Store.ruleActiveNow(it) }
        customCard(
            custom, "⛔", "时段禁用",
            when {
                !rulesOn && rules.isEmpty() -> "功能未开启 · 点进入添加规则"
                !rulesOn -> "${rules.size} 条规则 · 功能已关闭，到「设置」打开开关"
                rules.isEmpty() -> "功能已开启 · 还没有规则，点进入添加"
                activeCnt > 0 -> "${rules.size} 条规则 · $activeCnt 条正在禁用中"
                else -> "${rules.size} 条规则 · 等待到达禁用时段"
            }
        ) { showRulesDialog() }

        customCard(custom, "📅", "日历", "截止日期总览 · 红色数字表示当天有待办截止") {
            flipper.displayedChild = 3
        }

        customCard(
            custom, "🔑", "解锁密码",
            if (Store.pin(this) == null) "未设置 · 用于锁机期间提前结束的验证"
            else "已设置 · 点按修改"
        ) { showSetPin() }

        customCard(custom, "🧾", "逃生记录", "提前结束锁机的留痕 · ${Store.escapes(this).size} 条") {
            showEscapes()
        }

        val mins = Store.widgetDurations(this).joinToString("/")
        customCard(custom, "🧩", "桌面小组件", "锁机按钮 $mins · 点按去「设置」编辑") {
            flipper.displayedChild = 2
            highlight(2)
        }
    }

    private fun quickFuncRow(
        parent: LinearLayout,
        icon: String,
        name: String,
        key: String,
        desc: String
    ) {
        val on = Store.switch(this, key)
        val card = spinedCard(if (on) "#2C5F4F" else "#D8D6CE") { inner ->
            inner.addView(
                TextView(this@MainActivity).apply {
                    text = icon
                    textSize = 18f
                    setPadding(0, 0, dp(10), 0)
                }
            )
            val info = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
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
                    text = desc
                    textSize = 12f
                    setTextColor(Color.parseColor("#A8A8A0"))
                    setPadding(0, dp(2), 0, 0)
                }
            )
            inner.addView(
                info,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val sw = Switch(this@MainActivity)
            sw.isChecked = on
            sw.setOnCheckedChangeListener { _, checked ->
                Store.setSwitch(this@MainActivity, key, checked)
                if (key == "planning" && !checked) Store.setPlanningLock(this@MainActivity, false)
                toast(if (checked) "「$name」已开启" else "「$name」已关闭")
                renderFuncs()
            }
            inner.addView(sw)
        }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(0, dp(6), 0, 0)
        parent.addView(card, lp)
    }

    private fun customCard(
        parent: LinearLayout,
        icon: String,
        name: String,
        desc: String,
        onClick: () -> Unit
    ) {
        val card = spinedCard("#E8833A") { inner ->
            inner.addView(
                TextView(this@MainActivity).apply {
                    text = icon
                    textSize = 18f
                    setPadding(0, 0, dp(10), 0)
                }
            )
            val info = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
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
                    text = desc
                    textSize = 12f
                    setTextColor(Color.parseColor("#6E6E68"))
                    setPadding(0, dp(2), 0, 0)
                }
            )
            inner.addView(
                info,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            inner.addView(
                TextView(this@MainActivity).apply {
                    text = "›"
                    textSize = 18f
                    setTextColor(Color.parseColor("#C4C4BC"))
                    setPadding(dp(6), 0, 0, 0)
                }
            )
            inner.setOnClickListener { onClick() }
        }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(0, dp(6), 0, 0)
        parent.addView(card, lp)
    }

    // ---------- 白名单弹窗 ----------
    private fun showWhitelistDialog() {
        val lv = ListView(this)
        lv.divider = null
        lv.adapter = AppAdapter()
        AlertDialog.Builder(this)
            .setTitle("白名单 · 锁机期间可用")
            .setView(lv)
            .setNegativeButton("完成", null)
            .show()
    }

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
                renderFuncs()
            }
            return view
        }
    }

    // ---------- 时段禁用规则弹窗 ----------
    private fun showRulesDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        fun rebuild() {
            box.removeAllViews()
            val rules = Store.rules(this@MainActivity)
            if (rules.isEmpty()) {
                box.addView(
                    TextView(this@MainActivity).apply {
                        text = "还没有规则\n点下方「添加规则」→ 选应用 → 选时段\n例如：每天 22:00–23:00 只禁抖音，其他 App 不受影响"
                        textSize = 13f
                        setTextColor(Color.parseColor("#A8A8A0"))
                        setPadding(dp(4), dp(12), dp(4), dp(16))
                    }
                )
                return
            }
            val swOn = Store.switch(this@MainActivity, "timeRules")
            rules.forEach { r ->
                val active = Store.ruleActiveNow(r) && swOn
                val status = when {
                    !swOn -> "功能已关闭 · 到「设置」打开开关才生效"
                    active -> "禁用中 · ${fmtMin(r.endMin)} 解除"
                    else -> "等待生效 · ${fmtMin(r.startMin)} 开始禁用"
                }
                val statusColor = when {
                    !swOn -> "#A8A8A0"
                    active -> "#D64545"
                    else -> "#6E6E68"
                }
                val card = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    background = cardBg()
                    addView(
                        TextView(this@MainActivity).apply {
                            text = "「${r.appLabel}」每天 ${fmtMin(r.startMin)}–${fmtMin(r.endMin)} 禁用"
                            textSize = 14f
                            setTextColor(Color.parseColor("#1C1C1A"))
                            setTypeface(typeface, Typeface.BOLD)
                        }
                    )
                    addView(
                        TextView(this@MainActivity).apply {
                            text = "$status · 点按改时段，长按删除"
                            textSize = 12f
                            setTextColor(Color.parseColor(statusColor))
                            setPadding(0, dp(3), 0, 0)
                        }
                    )
                    setOnClickListener {
                        pickRuleTimes(r.appLabel) { s, e ->
                            Store.updateRule(this@MainActivity, r.id, s, e)
                            rebuild()
                            renderFuncs()
                            toast("已更新：每天 ${fmtMin(s)}–${fmtMin(e)}")
                        }
                    }
                    setOnLongClickListener {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("删除规则")
                            .setMessage("不再限制「${r.appLabel}」？")
                            .setPositiveButton("删除") { _, _ ->
                                Store.removeRule(this@MainActivity, r.id)
                                rebuild()
                                renderFuncs()
                            }
                            .setNegativeButton("取消", null)
                            .show()
                        true
                    }
                }
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.setMargins(0, dp(6), 0, 0)
                box.addView(card, lp)
            }
        }
        rebuild()
        AlertDialog.Builder(this)
            .setTitle("时段禁用 · 规则管理")
            .setView(box)
            .setPositiveButton("＋ 添加规则") { _, _ -> showAddRule() }
            .setNegativeButton("完成", null)
            .show()
    }

    private fun showAddRule() {
        if (apps.isEmpty()) return
        val names = apps.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("禁用哪个 App？（只禁选中的这一个）")
            .setItems(names) { _, w ->
                val (label, pkg) = apps[w]
                pickRuleTimes(label) { s, e ->
                    Store.addRule(this, pkg, label, s, e)
                    renderFuncs()
                    toast("已设置：每天 ${fmtMin(s)}–${fmtMin(e)} 禁用「$label」")
                }
            }
            .show()
    }

    /** 连续两个时间选择器：先开始、后结束，支持跨零点 */
    private fun pickRuleTimes(label: String, done: (Int, Int) -> Unit) {
        var startMin = 22 * 60
        TimePickerDialog(this, { _, h, m ->
            startMin = h * 60 + m
            TimePickerDialog(this, { _, h2, m2 ->
                val endMin = h2 * 60 + m2
                if (endMin == startMin) {
                    toast("起止时间相同")
                    return@TimePickerDialog
                }
                done(startMin, endMin)
            }, 23, 0, true).show()
        }, 22, 0, true).show()
    }

    // ---------- 新建待办 ----------
    private fun showAddTodo() {
        var startCal = Calendar.getInstance().apply { add(Calendar.MINUTE, 10) }
        var endCal = (startCal.clone() as Calendar).apply { add(Calendar.MINUTE, 45) }

        val view = layoutInflater.inflate(R.layout.dialog_add_todo, null)
        val et = view.findViewById<EditText>(R.id.etTodoTitle)
        val tvStart = view.findViewById<TextView>(R.id.tvStartVal)
        val tvEnd = view.findViewById<TextView>(R.id.tvEndVal)
        val fmtFull = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)

        fun pickDateTime(cal: Calendar, after: () -> Unit) {
            DatePickerDialog(
                this, { _, y, m, d ->
                    cal.set(y, m, d)
                    TimePickerDialog(this, { _, h, min ->
                        cal.set(Calendar.HOUR_OF_DAY, h)
                        cal.set(Calendar.MINUTE, min)
                        after()
                    }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
                },
                cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        fun upd() {
            tvStart.text = fmtFull.format(Date(startCal.timeInMillis))
            tvEnd.text = fmtFull.format(Date(endCal.timeInMillis))
        }
        upd()
        view.findViewById<View>(R.id.rowStart).setOnClickListener { pickDateTime(startCal) { upd() } }
        view.findViewById<View>(R.id.rowEnd).setOnClickListener { pickDateTime(endCal) { upd() } }

        AlertDialog.Builder(this)
            .setView(view)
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

    // ---------- 数据统计页 ----------
    private fun renderStats() {
        // 每周专注柱状图
        val chart = findViewById<LinearLayout>(R.id.chartBox)
        chart.removeAllViews()
        val bars = Store.weeklyBars(this)
        val streak = Store.streak(this)
        chart.addView(
            TextView(this).apply {
                text = if (streak > 0) "本周合计 ${bars.sum()} 分钟 · 🔥 已连续 $streak 天有专注"
                else "本周合计 ${bars.sum()} 分钟 · 完成一次锁机就会点亮一天"
                textSize = 13f
                setTextColor(Color.parseColor("#6E6E68"))
                setPadding(dp(2), 0, dp(2), dp(8))
            }
        )
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val max = bars.maxOrNull() ?: 0
        val dayLabels = arrayOf("6天前", "5天前", "4天前", "3天前", "前天", "昨天", "今天")
        bars.forEachIndexed { i, v ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
            col.addView(
                TextView(this).apply {
                    text = if (v > 0) "$v" else ""
                    textSize = 10f
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#6E6E68"))
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            val barHeight = if (max == 0) dp(4) else maxOf(dp(4), dp(6 + 84 * v / max))
            col.addView(
                View(this).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(4).toFloat()
                        setColor(
                            if (i == 6) Color.parseColor("#E8833A")
                            else Color.parseColor("#2C5F4F")
                        )
                    }
                },
                LinearLayout.LayoutParams(
                    dp(16), barHeight
                ).apply { setMargins(0, dp(3), 0, 0) }
            )
            col.addView(
                TextView(this).apply {
                    text = dayLabels[i]
                    textSize = 9f
                    gravity = Gravity.CENTER
                    setTextColor(
                        if (i == 6) Color.parseColor("#E8833A") else Color.parseColor("#A8A8A0")
                    )
                    setPadding(0, dp(4), 0, 0)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            row.addView(
                col,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
        }
        chart.addView(row)

        // 今日屏幕使用
        val screen = findViewById<LinearLayout>(R.id.screenBox)
        screen.removeAllViews()
        if (!hasUsageAccess()) {
            screen.addView(
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                    background = cardBg()
                    addView(
                        TextView(this@MainActivity).apply {
                            text = "统计屏幕和软件使用时长，需要「使用情况访问」权限"
                            textSize = 14f
                            setTextColor(Color.parseColor("#1C1C1A"))
                        }
                    )
                    addView(
                        Button(this@MainActivity).apply {
                            text = "去开启"
                            setOnClickListener {
                                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            }
                        },
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(0, dp(6), 0, 0) }
                    )
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            return
        }
        val (totalMin, topApps) = Store.todayScreen(this)
        screen.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = cardBg()
                addView(
                    TextView(this@MainActivity).apply {
                        text = fmtDur(totalMin)
                        textSize = 26f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(Color.parseColor("#2C5F4F"))
                    }
                )
                addView(
                    TextView(this@MainActivity).apply {
                        text = "今日屏幕总使用时长 · 专注了 ${Store.stats(this@MainActivity).todayMin} 分钟（占比 ${
                            if (totalMin > 0) Store.stats(this@MainActivity).todayMin * 100 / totalMin else 0
                        }%）"
                        textSize = 12f
                        setTextColor(Color.parseColor("#A8A8A0"))
                        setPadding(0, dp(2), 0, 0)
                    }
                )
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        if (topApps.isEmpty()) {
            screen.addView(
                TextView(this).apply {
                    text = "今天还没有可统计的应用使用记录"
                    textSize = 12f
                    setTextColor(Color.parseColor("#A8A8A0"))
                    setPadding(dp(4), dp(10), dp(4), dp(8))
                }
            )
            return
        }
        screen.addView(
            TextView(this).apply {
                text = "软件使用排行 · 今天"
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#1C1C1A"))
                setPadding(dp(4), dp(14), dp(4), dp(4))
            }
        )
        val maxApp = topApps.maxOf { it.minutes }
        topApps.forEach { a ->
            val rowApp = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(6), dp(4), dp(2))
            }
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(
                TextView(this).apply {
                    text = a.label
                    textSize = 14f
                    setTextColor(Color.parseColor("#1C1C1A"))
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            head.addView(
                TextView(this).apply {
                    text = fmtDur(a.minutes)
                    textSize = 13f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#6E6E68"))
                }
            )
            rowApp.addView(head)
            // 进度条：浅色轨道 + 深绿填充
            val track = LinearLayout(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    setColor(Color.parseColor("#E4EFEA"))
                }
            }
            val barW = if (maxApp == 0L) dp(4)
            else maxOf(dp(4), (resources.displayMetrics.widthPixels - dp(64)) * a.minutes.toInt() / maxApp.toInt())
            track.addView(
                View(this).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(3).toFloat()
                        setColor(Color.parseColor("#2C5F4F"))
                    }
                },
                LinearLayout.LayoutParams(barW, dp(6))
            )
            rowApp.addView(
                track,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(6)
                ).apply { setMargins(0, dp(4), 0, 0) }
            )
            screen.addView(
                rowApp,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
    }

    private fun fmtDur(min: Long): String =
        if (min >= 60) "${min / 60} 小时 ${min % 60} 分" else "$min 分钟"

    // ---------- 设置页 ----------
    private fun renderSettings() {
        val box = findViewById<LinearLayout>(R.id.switchBox)
        if (box == null || box.childCount > 0) return
        box.addView(sectionTitle("功能开关"))
        box.addView(
            TextView(this).apply {
                text = "打开的功能会显示在「功能」页 · 关掉即从功能区隐藏"
                textSize = 12f
                setTextColor(Color.parseColor("#A8A8A0"))
                setPadding(dp(4), 0, dp(4), dp(4))
            }
        )
        switchRow(box, "到点自动锁机", "autoLock", "待办开始时间一到，自动进入全屏锁机")
        switchRow(box, "音乐类退后台即关", "killMusic", "锁机期间音乐/听书类应用退到后台立即关闭")
        switchRow(box, "时段禁用", "timeRules", "规则在「功能」页的时段禁用卡片里管理")
        switchRow(box, "强制规划", "planning", "每晚 22:00 查明天的计划，0:00–5:00 查当天的计划")
        switchRow(box, "截止提醒", "remind", "截止日期前 5 天上午 9:00 推送提醒")
        switchRow(box, "逃生口（提前结束锁机）", "escape", "关闭后锁机期间无法提前结束，只能等倒计时走完")
    }

    private fun renderWidgetInfo() {
        val box = findViewById<LinearLayout>(R.id.widgetBox) ?: return
        box.removeAllViews()
        val mins = Store.widgetDurations(this)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.WHITE)
            }
        }
        row.addView(
            TextView(this).apply {
                text = "🧩"
                textSize = 18f
                setPadding(0, 0, dp(10), 0)
            }
        )
        row.addView(
            TextView(this).apply {
                text = "当前按钮：${mins.joinToString(" / ") { "${it}分" }}\n点右上「编辑」修改按钮组合"
                textSize = 13f
                setTextColor(Color.parseColor("#1C1C1A"))
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        box.addView(row)
    }

    private fun showWidgetConfig() {
        val et = EditText(this).apply {
            hint = "例如：25,45,90（逗号分隔，1–600 分钟，最多 4 个）"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_CLASS_TEXT
            setText(Store.widgetDurations(this@MainActivity).joinToString(","))
        }
        AlertDialog.Builder(this)
            .setTitle("小组件锁机按钮")
            .setMessage("用逗号分隔分钟数，桌面小组件会按顺序显示这些按钮。")
            .setView(et)
            .setPositiveButton("保存") { _, _ ->
                val list = et.text.toString().split(",", "，")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it in 1..600 }
                    .distinct()
                    .take(4)
                if (list.isEmpty()) {
                    toast("没有有效数字，未保存")
                    return@setPositiveButton
                }
                Store.setWidgetDurations(this, list)
                renderWidgetInfo()
                pushWidgetUpdate()
                toast("已保存 · 桌面小组件已更新")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun pushWidgetUpdate() {
        try {
            val am = android.appwidget.AppWidgetManager.getInstance(this)
            val ids = am.getAppWidgetIds(ComponentName(this, WidgetReceiver::class.java))
            if (ids.isNotEmpty()) WidgetReceiver.pushAll(this, am, ids)
        } catch (_: Exception) {
        }
    }

    /** 请求系统把小组件直接添加到桌面（无需长按桌面手动添加） */
    private fun pinWidget() {
        try {
            val am = android.appwidget.AppWidgetManager.getInstance(this)
            val provider = ComponentName(this, WidgetReceiver::class.java)
            if (am.isRequestPinAppWidgetSupported) {
                am.requestPinAppWidget(provider, null, null)
                toast("在弹窗里确认即可添加到桌面")
            } else {
                toast("此系统不支持一键添加，请长按桌面 → 小组件 → 强制自律")
            }
        } catch (_: Exception) {
            toast("添加失败，请长按桌面 → 小组件 → 强制自律")
        }
    }

    private fun sectionTitle(text: String): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#1C1C1A"))
            setPadding(dp(4), dp(8), dp(4), dp(4))
        }

    private fun switchRow(target: LinearLayout, name: String, key: String, desc: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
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
                text = desc
                textSize = 12f
                setTextColor(Color.parseColor("#A8A8A0"))
            }
        )
        box.addView(
            info,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val sw = Switch(this@MainActivity)
        sw.isChecked = Store.switch(this@MainActivity, key)
        sw.setOnCheckedChangeListener { _, on ->
            Store.setSwitch(this@MainActivity, key, on)
            if (key == "planning" && !on) Store.setPlanningLock(this@MainActivity, false)
            if (key == "remind") {
                // 开关变化后重新调度所有待办提醒
                Store.todos(this@MainActivity).forEach { t ->
                    if (on) Store.scheduleRemind(this@MainActivity, t)
                    else Store.cancelRemind(this@MainActivity, t.id)
                }
            }
            renderFuncs()
        }
        box.addView(sw)
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(0, dp(4), 0, 0)
        target.addView(box, lp)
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
    }

    private fun permRow(name: String, ok: Boolean, action: String, go: () -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = cardBg()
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
                renderFuncs()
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

    private fun highlight(idx: Int) {
        tabs.forEachIndexed { i, b ->
            b.setTextColor(
                if (i == idx) Color.parseColor("#2C5F4F") else Color.parseColor("#A8A8A0")
            )
            b.setTypeface(b.typeface, if (i == idx) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------- 自有风格卡片：白色圆角 + 浅描边 ----------
    private fun cardBg(): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        setColor(Color.WHITE)
        setStroke(dp(1), Color.parseColor("#E7E5DE"))
    }

    /** 铁面风卡片：左侧 4dp 色条 + 白卡内容 */
    private fun spinedCard(spineColor: String, build: (LinearLayout) -> Unit): LinearLayout {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = cardBg()
        }
        outer.addView(
            View(this).apply { setBackgroundColor(Color.parseColor(spineColor)) },
            LinearLayout.LayoutParams(dp(4), ViewGroup.LayoutParams.MATCH_PARENT)
        )
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        build(inner)
        outer.addView(
            inner,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )
        return outer
    }

    private fun fmt(ms: Long): String =
        SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(ms))

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // ---------- 禁用时段命中提示 ----------
    private fun showBlocked(app: String) {
        AlertDialog.Builder(this)
            .setTitle("应用已被禁用")
            .setMessage("「$app」当前处于你设置的禁用时段，到点后会自动恢复。")
            .setPositiveButton("知道了", null)
            .show()
    }

    // ---------- 时段格式 ----------
    private fun fmtMin(m: Int): String =
        String.format(Locale.CHINA, "%02d:%02d", m / 60, m % 60)

    // ---------- 日历 ----------
    private fun sameDay(ms: Long, c2: Calendar): Boolean {
        val c1 = Calendar.getInstance()
        c1.timeInMillis = ms
        return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
            c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
    }

    private fun buildCalendar() {
        findViewById<TextView>(R.id.calTitle).text =
            SimpleDateFormat("yyyy年M月", Locale.CHINA).format(monthCal.time)
        val grid = findViewById<GridLayout>(R.id.calGrid)
        grid.removeAllViews()
        val cellW = (resources.displayMetrics.widthPixels - dp(32) - dp(16)) / 7

        // 显式指定行+列，避免 GridLayout 自动流式排布导致的错位
        fun cellOf(row: Int, col: Int, h: Int): GridLayout.LayoutParams =
            GridLayout.LayoutParams(
                GridLayout.spec(row, 1),
                GridLayout.spec(col, 1, 1f)
            ).apply {
                width = cellW
                height = dp(h)
            }

        // 星期表头
        arrayOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { col, l ->
            val tv = TextView(this).apply {
                text = l
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#A8A8A0"))
            }
            grid.addView(tv, cellOf(0, col, 24))
        }

        val first = (monthCal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
        // 周一为第一列：周一→0 … 周日→6
        val offset = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val days = first.getActualMaximum(Calendar.DAY_OF_MONTH)
        val all = Store.todos(this)
        for (d in 1..days) {
            val pos = offset + d - 1
            val col = pos % 7
            val row = 1 + pos / 7
            val dayCal = (first.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, d) }
            val dayTodos = all.filter { sameDay(it.end, dayCal) }
            val hasTodo = dayTodos.isNotEmpty()
            val isToday = sameDay(System.currentTimeMillis(), dayCal)
            val isSelected = sameDay(selectedDay.timeInMillis, dayCal)

            val cellBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(1), dp(2), dp(1), dp(1))
                if (isSelected || isToday) {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat()
                        setColor(
                            if (isSelected) Color.parseColor("#2C5F4F")
                            else Color.parseColor("#E4EFEA")
                        )
                    }
                }
                addView(
                    TextView(this@MainActivity).apply {
                        text = d.toString()
                        textSize = 13f
                        gravity = Gravity.CENTER
                        setTextColor(
                            when {
                                isSelected -> Color.WHITE
                                hasTodo -> Color.parseColor("#D64545") // 有截止待办：标红
                                else -> Color.parseColor("#1C1C1A")
                            }
                        )
                        setTypeface(typeface, if (hasTodo || isSelected) Typeface.BOLD else Typeface.NORMAL)
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(17)
                    )
                )
                dayTodos.take(2).forEach { t ->
                    addView(
                        TextView(this@MainActivity).apply {
                            text = t.title.take(4)
                            textSize = 9f
                            gravity = Gravity.CENTER
                            maxLines = 1
                            setTextColor(
                                if (isSelected) Color.WHITE else Color.parseColor("#D64545")
                            )
                        },
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
                if (dayTodos.size > 2) {
                    addView(
                        TextView(this@MainActivity).apply {
                            text = "+${dayTodos.size - 2}"
                            textSize = 8f
                            gravity = Gravity.CENTER
                            setTextColor(
                                if (isSelected) Color.WHITE else Color.parseColor("#A8A8A0")
                            )
                        },
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
                setOnClickListener {
                    selectedDay = (dayCal.clone() as Calendar)
                    calShowAll = false
                    buildCalendar()
                }
            }
            grid.addView(cellBox, cellOf(row, col, 56))
        }
        renderCalList()
    }

    private fun renderCalList() {
        val box = findViewById<LinearLayout>(R.id.calListBox)
        box.removeAllViews()

        // 标题行：全部近期截止 / 某一天
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), 0)
        }
        val title = TextView(this).apply {
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#1C1C1A"))
        }
        titleRow.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!calShowAll) {
            titleRow.addView(
                TextView(this).apply {
                    text = "查看全部近期截止"
                    textSize = 12f
                    setTextColor(Color.parseColor("#2C5F4F"))
                    setPadding(dp(8), dp(4), dp(4), dp(4))
                    setOnClickListener { calShowAll = true; renderCalList() }
                }
            )
        }
        box.addView(titleRow)

        val list: List<Todo> = if (calShowAll) {
            title.text = "近期截止"
            val now = System.currentTimeMillis()
            Store.todos(this)
                .filter { !it.done && it.end >= now }
                .sortedBy { it.end }
                .take(15)
        } else {
            title.text = SimpleDateFormat("M月d日", Locale.CHINA).format(selectedDay.time) + " 截止"
            val day0 = (selectedDay.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val t0 = day0.timeInMillis
            val t1 = t0 + 86_400_000
            Store.todos(this).filter { it.end in t0 until t1 }.sortedBy { it.end }
        }

        if (list.isEmpty()) {
            box.addView(
                TextView(this).apply {
                    text = if (calShowAll) "近期没有截止的待办\n新建待办后，这里会按时间列出所有截止任务"
                    else "这一天没有截止的待办"
                    textSize = 12f
                    setTextColor(Color.parseColor("#A8A8A0"))
                    setPadding(dp(4), dp(8), dp(4), dp(8))
                }
            )
            return
        }
        val dayFmt = SimpleDateFormat("M月d日 E HH:mm", Locale.CHINA)
        list.forEach { t ->
            val tv = TextView(this).apply {
                text = if (calShowAll) {
                    "${dayFmt.format(Date(t.end))} 截止\n${t.title} · ${fmt(t.start)} 开始"
                } else {
                    "${t.title}\n${fmt(t.start)} – ${fmt(t.end)}${if (t.done) " · 已完成" else ""}"
                }
                textSize = 14f
                setTextColor(Color.parseColor("#1C1C1A"))
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = cardBg()
                setOnClickListener {
                    Store.setDone(this@MainActivity, t.id, !t.done)
                    refresh()
                }
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("删除待办")
                        .setMessage(t.title)
                        .setPositiveButton("删除") { _, _ ->
                            Store.removeTodo(this@MainActivity, t.id)
                            refresh()
                        }
                        .setNegativeButton("取消", null)
                        .show()
                    true
                }
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, dp(6), 0, 0)
            box.addView(tv, lp)
        }
    }
}
