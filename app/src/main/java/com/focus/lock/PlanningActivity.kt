package com.focus.lock

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 强制规划：计划没写完，手机不能用。
 * 22:00–24:00 触发 → 规划明天；0:00–5:00 触发 → 规划当天（防止当天懈怠）。
 */
class PlanningActivity : Activity() {

    private lateinit var startCal: Calendar
    private lateinit var endCal: Calendar
    private var gateDay = -1L
    private var targetLabel = "明天"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        setContentView(R.layout.activity_planning)

        gateDay = intent.getLongExtra("gateDay", Store.dayIndexOf(1))
        targetLabel = if (gateDay == Store.dayIndexOf(0)) "今天" else "明天"

        // 默认时间：明天 → 次日 09:00；今天 → 已过 8 点从现在起，否则今早 08:00
        val now = Calendar.getInstance()
        if (targetLabel == "今天" && now.get(Calendar.HOUR_OF_DAY) >= 8) {
            startCal = now.clone() as Calendar
            startCal.add(Calendar.MINUTE, 10)
            startCal.set(Calendar.SECOND, 0)
            startCal.set(Calendar.MILLISECOND, 0)
        } else {
            startCal = Calendar.getInstance().apply {
                timeInMillis = gateDay * 86_400_000
                set(Calendar.HOUR_OF_DAY, if (targetLabel == "今天") 8 else 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }
        endCal = (startCal.clone() as Calendar).apply { add(Calendar.MINUTE, 180) }
        upd()

        findViewById<TextView>(R.id.tvPlanTitle).text = "规划 $targetLabel"
        findViewById<TextView>(R.id.tvPlanDesc).text =
            "$targetLabel 的计划还没有写。写完至少一条 $targetLabel 的待办，手机才能继续使用。"
        findViewById<EditText>(R.id.etPlanTitle).hint =
            "$targetLabel 要做的事，如：高数第三章习题"

        findViewById<TextView>(R.id.tvPlanStart).setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                startCal.set(Calendar.HOUR_OF_DAY, h)
                startCal.set(Calendar.MINUTE, m)
                upd()
            }, startCal.get(Calendar.HOUR_OF_DAY), startCal.get(Calendar.MINUTE), true).show()
        }
        findViewById<TextView>(R.id.tvPlanEnd).setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                endCal.set(Calendar.HOUR_OF_DAY, h)
                endCal.set(Calendar.MINUTE, m)
                upd()
            }, endCal.get(Calendar.HOUR_OF_DAY), endCal.get(Calendar.MINUTE), true).show()
        }

        findViewById<Button>(R.id.btnPlanSave).setOnClickListener {
            if (endCal.timeInMillis <= startCal.timeInMillis) {
                Toast.makeText(this, "结束需晚于开始", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val title = findViewById<EditText>(R.id.etPlanTitle).text.toString()
                .trim().ifEmpty { "${targetLabel}的专注任务" }
            Store.addTodo(this, title, startCal.timeInMillis, endCal.timeInMillis)
            Store.setPlanGateDay(this, gateDay)
            Store.setPlanningLock(this, false)
            if (!Store.rulesActive(this) && Store.lockEnd(this) <= System.currentTimeMillis()) {
                LockService.stop(this)
            }
            Toast.makeText(this, "已规划$targetLabel · 手机解锁", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun upd() {
        val fmt = SimpleDateFormat("HH:mm", Locale.CHINA)
        findViewById<TextView>(R.id.tvPlanStart).text =
            "开始：$targetLabel ${fmt.format(Date(startCal.timeInMillis))}"
        findViewById<TextView>(R.id.tvPlanEnd).text =
            "结束：$targetLabel ${fmt.format(Date(endCal.timeInMillis))}"
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 必须完成规划才能退出
    }

    companion object {
        fun block(c: Context, gateDay: Long = Store.dayIndexOf(1)) {
            val i = Intent(c, PlanningActivity::class.java)
                .putExtra("gateDay", gateDay)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                        or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                        or Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            try {
                c.startActivity(i)
            } catch (_: Exception) {
            }
        }
    }
}
