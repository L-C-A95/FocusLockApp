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

/** 强制规划：明天的计划没写完，手机不能用 */
class PlanningActivity : Activity() {

    private lateinit var startCal: Calendar
    private lateinit var endCal: Calendar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        setContentView(R.layout.activity_planning)

        startCal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        endCal = (startCal.clone() as Calendar).apply { add(Calendar.MINUTE, 180) }
        upd()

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
                .trim().ifEmpty { "明天的专注任务" }
            Store.addTodo(this, title, startCal.timeInMillis, endCal.timeInMillis)
            Store.setPlanningLock(this, false)
            if (Store.rules(this).isEmpty() && Store.lockEnd(this) <= System.currentTimeMillis()) {
                LockService.stop(this)
            }
            Toast.makeText(this, "已规划明天 · 手机解锁", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun upd() {
        val fmt = SimpleDateFormat("HH:mm", Locale.CHINA)
        findViewById<TextView>(R.id.tvPlanStart).text =
            "开始：明天 ${fmt.format(Date(startCal.timeInMillis))}"
        findViewById<TextView>(R.id.tvPlanEnd).text =
            "结束：明天 ${fmt.format(Date(endCal.timeInMillis))}"
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 必须完成规划才能退出
    }

    companion object {
        fun block(c: Context) {
            val i = Intent(c, PlanningActivity::class.java).addFlags(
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
