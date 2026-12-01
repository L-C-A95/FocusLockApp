package com.focus.lock

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LockActivity : Activity() {

    private lateinit var cd: TextView
    private lateinit var deadline: TextView
    private val h = Handler(Looper.getMainLooper())
    private var taskName = "临时锁机"
    private var pendingShot: Uri? = null
    private var pendingShotBtn: Button? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
        setContentView(R.layout.activity_lock)
        cd = findViewById(R.id.cdText)
        deadline = findViewById(R.id.deadline)

        val todoId = intent.getLongExtra("todoId", -1L)
        val t = if (todoId > 0) Store.todo(this, todoId) else null
        taskName = t?.title ?: "临时锁机"
        findViewById<TextView>(R.id.taskTitle).text = taskName
        deadline.text = t?.let { "截止 " + fmt(it.end) } ?: "到点自动解锁"

        findViewById<Button>(R.id.btnWhitelist).setOnClickListener { showWhitelistApps() }

        val giveUp = findViewById<Button>(R.id.btnGiveUp)
        giveUp.visibility =
            if (Store.switch(this, "escape")) View.VISIBLE else View.GONE
        giveUp.setOnClickListener { showEscapeReason() }
    }

    override fun onResume() {
        super.onResume()
        h.post(tickRunner)
    }

    override fun onPause() {
        super.onPause()
        h.removeCallbacks(tickRunner)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 锁机期间禁止返回退出
    }

    private val tickRunner = object : Runnable {
        override fun run() {
            val end = Store.lockEnd(this@LockActivity)
            val left = end - System.currentTimeMillis()
            if (left <= 0) {
                finishLock()
                return
            }
            val m = left / 60000
            val s = (left / 1000) % 60
            cd.text = String.format(Locale.CHINA, "%02d:%02d", m, s)
            h.postDelayed(this, 500)
        }
    }

    private fun finishLock() {
        val min = ((System.currentTimeMillis() - Store.lockStart(this)) / 60000).toInt()
        if (min > 0) Store.recordSession(this, min)
        Store.setLock(this, 0)
        if (!Store.rulesActive(this) && !Store.planningLock(this)) {
            LockService.stop(this)
        }
        Toast.makeText(this, "锁机完成，辛苦了", Toast.LENGTH_SHORT).show()
        finish()
    }

    // ---------- 提前结束：理由（必填）+ 成果截图（可选）+ 密码 ----------
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1001 && resultCode == RESULT_OK) {
            pendingShot = data?.data
            pendingShotBtn?.text = "已选择截图 ✓"
        }
    }

    private fun showEscapeReason() {
        pendingShot = null
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val et = EditText(this).apply { hint = "理由，如：第三章证明题已全部完成" }
        val btn = Button(this).apply {
            text = "选择成果截图（可选）"
            setOnClickListener {
                pendingShotBtn = this
                val i = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
                startActivityForResult(Intent.createChooser(i, "选择截图"), 1001)
            }
        }
        box.addView(et)
        box.addView(btn)
        AlertDialog.Builder(this)
            .setTitle("提前结束锁机 · 第 1 步：理由")
            .setMessage("提前结束必须留下理由；带成果截图更可信。记录会保存在\"逃生记录\"里，供日后复盘。")
            .setView(box)
            .setPositiveButton("下一步") { _, _ ->
                val reason = et.text.toString().trim()
                if (reason.isEmpty()) {
                    Toast.makeText(this, "必须填写理由", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                showEscapePassword(reason)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showEscapePassword(reason: String) {
        if (Store.pin(this) == null) {
            // 首次使用：先设置密码
            val et = EditText(this).apply {
                hint = "设置 4-6 位数字密码"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            }
            AlertDialog.Builder(this)
                .setTitle("首次使用 · 设置解锁密码")
                .setView(et)
                .setPositiveButton("保存") { _, _ ->
                    val p = et.text.toString()
                    if (p.length !in 4..6) {
                        Toast.makeText(this, "密码需 4-6 位", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    Store.setPin(this, p)
                    Toast.makeText(this, "密码已保存，请再输入一次完成解锁", Toast.LENGTH_SHORT).show()
                    askPin(reason)
                }
                .setNegativeButton("取消", null)
                .show()
        } else {
            askPin(reason)
        }
    }

    private fun askPin(reason: String) {
        val et = EditText(this).apply {
            hint = "输入解锁密码"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("提前结束锁机 · 第 2 步：密码")
            .setView(et)
            .setPositiveButton("解锁") { _, _ ->
                if (Store.checkPin(this, et.text.toString())) {
                    doEscape(reason)
                } else {
                    Toast.makeText(this, "密码错误，锁机继续", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun doEscape(reason: String) {
        Store.addEscape(
            this,
            Store.Escape(System.currentTimeMillis(), taskName, reason, pendingShot != null)
        )
        Store.setLock(this, 0)
        if (!Store.rulesActive(this) && !Store.planningLock(this)) {
            LockService.stop(this)
        }
        Toast.makeText(this, "已记录理由，锁机结束", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showWhitelistApps() {
        val pm = packageManager
        val wl = Store.whitelist(this)
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .filter { it.second in wl }
            .distinctBy { it.second }
        if (apps.isEmpty()) {
            Toast.makeText(this, "白名单为空，去 App 里添加", Toast.LENGTH_SHORT).show()
            return
        }
        val names = apps.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("白名单应用")
            .setItems(names) { _, w ->
                pm.getLaunchIntentForPackage(apps[w].second)?.let { startActivity(it) }
            }
            .show()
    }

    private fun fmt(ms: Long): String =
        SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(ms))

    companion object {
        fun block(c: Context) {
            val i = Intent(c, LockActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                    or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    or Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            try {
                c.startActivity(i)
            } catch (_: Exception) {
            }
        }

        fun finishLock(c: Context) {
            Store.setLock(c, 0)
            LockService.stop(c)
        }
    }
}
