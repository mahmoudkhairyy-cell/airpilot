// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * «الأوامر اليومية»: list, add and delete scheduled hub jobs. They run on the
 * app's alarm scheduler with no model and no network, and their result lands
 * in the chat thread.
 */
class DailyOrdersActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var empty: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff0b1220.toInt())
            setPadding(dp(16), dp(26), dp(16), dp(14))
        }
        root.addView(TextView(this).apply {
            text = "الأوامر اليومية"
            setTextColor(0xffe2e8f0.toInt())
            textSize = 22f
        })
        root.addView(TextView(this).apply {
            text = "أوامر بتشتغل لوحدها كل يوم أو كل أسبوع، من غير إنترنت."
            setTextColor(0xff64748b.toInt())
            textSize = 12f
            setPadding(0, dp(4), 0, dp(10))
        })

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        empty = TextView(this).apply {
            text = "لسه مفيش أوامر. اضغط «أضف أمر»."
            setTextColor(0xff93c5fd.toInt())
            textSize = 13f
        }
        root.addView(
            ScrollView(this).apply {
                addView(list)
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        root.addView(Button(this).apply {
            text = "أضف أمر"
            setOnClickListener { addDialog() }
        })
        setContentView(root)
        render()
    }

    private fun render() {
        list.removeAllViews()
        val tasks = runCatching { DailyOrders.hubTasks(this) }.getOrDefault(emptyList())
        empty.visibility = if (tasks.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        list.addView(empty)
        val fmt = SimpleDateFormat("d MMM HH:mm", Locale.US)
        for (task in tasks) {
            val job = DailyOrders.jobOf(task.prompt) ?: continue
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    setColor(0xff16213a.toInt())
                    cornerRadius = dp(14).toFloat()
                    setStroke(1, 0xff22d3ee.toInt())
                }
            }
            row.addView(TextView(this).apply {
                text = DailyOrders.labelOf(job)
                setTextColor(0xffe2e8f0.toInt())
                textSize = 15f
            })
            row.addView(TextView(this).apply {
                text = DailyOrders.timeLabel(task)
                setTextColor(0xff93c5fd.toInt())
                textSize = 12f
            })
            if (task.lastRunAt > 0) {
                row.addView(TextView(this).apply {
                    text = "آخر مرة: " + fmt.format(Date(task.lastRunAt))
                    setTextColor(0xff64748b.toInt())
                    textSize = 11f
                })
            }
            row.addView(Button(this).apply {
                text = "امسح الأمر"
                setOnClickListener {
                    runCatching { DailyOrders.remove(this@DailyOrdersActivity, task.id) }
                    render()
                }
            })
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            params.bottomMargin = dp(8)
            list.addView(row, params)
        }
    }

    private fun addDialog() {
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val selected = intArrayOf(0)
        for ((index, job) in DailyOrders.JOBS.withIndex()) {
            sheet.addView(CheckBox(this).apply {
                text = job.label
                isChecked = index == 0
                setOnCheckedChangeListener { _, checked ->
                    if (checked) {
                        selected[0] = index
                        for (i in 0 until sheet.childCount) {
                            val child = sheet.getChildAt(i)
                            if (child is CheckBox && child !== this) child.isChecked = false
                        }
                    }
                }
            })
        }
        val weekly = CheckBox(this).apply { text = "كل أسبوع (بدل كل يوم)" }
        sheet.addView(weekly)

        val daysRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val dayNames = listOf("أحد", "اتنين", "تلات", "أربع", "خميس", "جمعة", "سبت")
        val dayChecks = mutableListOf<CheckBox>()
        for (i in dayNames.indices) {
            val cb = CheckBox(this).apply {
                text = dayNames[i]
                textSize = 11f
                isChecked = i == 4
            }
            dayChecks += cb
            daysRow.addView(cb)
        }
        sheet.addView(daysRow)

        val timeLabel = TextView(this).apply {
            text = "الساعة: 09:00"
            setTextColor(0xffe2e8f0.toInt())
            setPadding(0, dp(8), 0, 0)
        }
        sheet.addView(timeLabel)
        val picked = intArrayOf(9, 0)
        sheet.addView(Button(this).apply {
            text = "اختار الوقت"
            setOnClickListener {
                TimePickerDialog(
                    this@DailyOrdersActivity,
                    { _, h, m ->
                        picked[0] = h
                        picked[1] = m
                        timeLabel.text = "الساعة: " + String.format("%02d:%02d", h, m)
                    },
                    picked[0],
                    picked[1],
                    true,
                ).show()
            }
        })

        AlertDialog.Builder(this)
            .setTitle("أمر يومي جديد")
            .setView(ScrollView(this).apply { addView(sheet) })
            .setNegativeButton("إلغاء") { d, _ -> d.dismiss() }
            .setPositiveButton("احفظ") { d, _ ->
                val job = DailyOrders.JOBS[selected[0]]
                var mask = 0
                for (i in dayChecks.indices) {
                    if (dayChecks[i].isChecked) mask = mask or (1 shl i)
                }
                if (mask == 0) mask = 0b0010000
                runCatching {
                    DailyOrders.add(this, job.id, picked[0], picked[1], weekly.isChecked, mask)
                }
                d.dismiss()
                render()
            }
            .show()
    }
}
