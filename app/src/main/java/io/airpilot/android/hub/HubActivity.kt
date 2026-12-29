// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.method.ScrollingMovementMethod
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plain, fast Hub screen: one tap per job (digest, mail files, photos, apps).
 * Everything heavy runs off the main thread; results land in the text panel.
 */
class HubActivity : Activity() {
    private lateinit var output: TextView
    private lateinit var engine: HubEngine
    private val scope = CoroutineScope(Dispatchers.Main)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = HubEngine(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff0b1220.toInt())
            setPadding(dp(16), dp(28), dp(16), dp(16))
        }
        val title = TextView(this).apply {
            text = "مركز التحكم"
            setTextColor(0xffe2e8f0.toInt())
            textSize = 22f
            setPadding(0, 0, 0, dp(10))
        }
        root.addView(title)
        root.addView(button("الأوامر اليومية") {
            startActivity(android.content.Intent(this, DailyOrdersActivity::class.java))
            ""
        })
        root.addView(button("المحادثة") {
            startActivity(android.content.Intent(this, ChatActivity::class.java))
            ""
        })
        root.addView(button("ملخص الإشعارات") { engine.digest() })
        root.addView(button("ملفات الإيميل (CSV)") { engine.mailCsvReport() })
        root.addView(button("خطة الصور") {
            val (_, report) = engine.photoPlanReport()
            report
        })
        root.addView(button("امسح المكرر واللقطات") {
            val (plan, report) = engine.photoPlanReport()
            if (plan.deletable.isEmpty()) report else {
                startActivity(HubRequestActivity.deletePhotosIntent(this, plan.deletable))
                "$report\n\nوافقت؟ أندرويد هيسألك تأكيد تاني."
            }
        })
        root.addView(button("رتّب الصور بالشهر") {
            val items = engine.scanPhotos()
            if (items.isEmpty()) "مش قادر أقرا الصور." else {
                startActivity(HubRequestActivity.organizeIntent(this, items.map { it.id }))
                "هيظهرلك تأكيد من أندرويد لترتيب ${items.size} صورة."
            }
        })
        root.addView(button("صور البطاقات") {
            startActivity(android.content.Intent(this, CardPhotosActivity::class.java))
            "فتحت صور البطاقات. علّم اللي عايز تمسحه."
        })
        root.addView(button("التطبيقات مرتبة") { engine.appPlanReport("all") })
        root.addView(button("تطبيقات مش مستخدمة") { engine.appPlanReport("unused") })
        root.addView(button("ابدأ يومي") { engine.startMyDay() })
        root.addView(button("إذن الصور") {
            requestMediaPermission()
            "لو ظهرلك طلب الإذن وافق عليه، وبعدها اضغط خطة الصور تاني."
        })
        root.addView(button("إذن الإشعارات") {
            startActivity(engine.openSettingsIntent("notifications"))
            "فعّل AirPilot Hub في قائمة «إذن الإشعارات»."
        })
        root.addView(button("إحصائيات الاستخدام") {
            startActivity(engine.openSettingsIntent("usage"))
            "اختار AirPilot Hub وفعّل «السماح بالوصول للاستخدام»."
        })
        root.addView(button("الوصول لكل الملفات") {
            startActivity(engine.openSettingsIntent("all_files"))
            "فعّل «الوصول لكل الملفات» عشان أقدر أقرا ملفات الإيميل اللي اتنزلت."
        })

        output = TextView(this).apply {
            setTextColor(0xff93c5fd.toInt())
            textSize = 14f
            movementMethod = ScrollingMovementMethod()
            setPadding(dp(12), dp(12), dp(12), dp(12))
            text = "اختار حاجة من فوق."
        }
        val panel = ScrollView(this).apply { addView(output) }
        root.addView(
            panel,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(12)
            },
        )
        setContentView(root)
        requestMediaPermission()
    }

    private fun requestMediaPermission() {
        val needed = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            runCatching { requestPermissions(missing.toTypedArray(), 77) }
        }
    }

    private fun button(label: String, work: () -> String): Button = Button(this).apply {
        text = label
        setTextColor(0xffe2e8f0.toInt())
        textSize = 15f
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply {
            setColor(0xff16213a.toInt())
            cornerRadius = dp(14).toFloat()
            setStroke(1, 0xff22d3ee.toInt())
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        params.bottomMargin = dp(8)
        layoutParams = params
        setOnClickListener {
            output.text = "بشتغل…"
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching(work).getOrElse { "حصل خطأ: ${it.message}" } }
                if (result.isNotBlank()) {
                    runCatching { ChatStore(this@HubActivity).append(ChatStore.ROLE_APP, result, ChatStore.KIND_JOB) }
                }
                output.text = result.ifBlank { "اتنفذ." }
            }
        }
    }
}
