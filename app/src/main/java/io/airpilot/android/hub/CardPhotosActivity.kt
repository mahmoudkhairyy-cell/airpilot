// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.method.ScrollingMovementMethod
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * «صور البطاقات»: lists photo candidates that look like a national ID,
 * driving licence, passport page or other card, newest first, and lets the
 * user mark what to delete. Nothing is ever pre-selected and nothing is
 * deleted without the Android confirmation dialog.
 */
class CardPhotosActivity : Activity() {
    private lateinit var scanner: CardScanner
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private lateinit var deleteButton: Button
    private val scope = CoroutineScope(Dispatchers.Main)
    private val marked = LinkedHashMap<Long, CardCandidate>()
    private var candidates: List<CardCandidate> = emptyList()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scanner = CardScanner(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff0b1220.toInt())
            setPadding(dp(16), dp(26), dp(16), dp(14))
        }
        root.addView(TextView(this).apply {
            text = "صور البطاقات"
            setTextColor(0xffe2e8f0.toInt())
            textSize = 22f
        })
        status = TextView(this).apply {
            text = "بدور على صور ممكن تكون بطاقة…"
            setTextColor(0xff93c5fd.toInt())
            textSize = 13f
            setPadding(0, dp(6), 0, dp(10))
        }
        root.addView(status)

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(
            ScrollView(this).apply { addView(list) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        deleteButton = Button(this).apply {
            text = "امسح المحدد"
            isEnabled = false
            setOnClickListener { confirmDelete() }
        }
        bar.addView(
            deleteButton,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        bar.addView(Button(this).apply {
            text = "تحديث"
            setOnClickListener { load() }
        })
        root.addView(bar)

        setContentView(root)
        requestMediaPermission()
        load()
    }

    private fun requestMediaPermission() {
        val needed = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) runCatching { requestPermissions(missing.toTypedArray(), 78) }
    }

    private fun load() {
        marked.clear()
        updateDeleteButton()
        list.removeAllViews()
        status.text = "بدور على صور ممكن تكون بطاقة…"
        scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { scanner.localCandidates() }.getOrDefault(emptyList()) }
            candidates = found
            render(found)
            if (found.isNotEmpty() && scanner.hasVisionKey()) {
                status.text = "بحقق في النتائج بموديل الصور…"
                val confirmed = withContext(Dispatchers.IO) {
                    runCatching {
                        val kept = mutableListOf<CardCandidate>()
                        for (candidate in found.take(8)) {
                            val verdict = scanner.looksLikeCard(candidate.photo)
                            if (verdict != false) kept += candidate
                        }
                        kept
                    }.getOrDefault(found)
                }
                if (confirmed.size != found.size) {
                    candidates = confirmed
                    render(confirmed)
                }
                status.text = "خلاص. راجع الصور وعلّم اللي عايز تمسحه."
            } else {
                status.text = if (found.isEmpty()) {
                    "ملقيتش صور شكلها بطاقة. لو فيه واحدة ناقصة، اسمها أو ألبومها مش فيه كلمة تدل عليها."
                } else {
                    "راجع الصور وعلّم اللي عايز تمسحه. مفيش حاجة متعلمة لوحدها."
                }
            }
        }
    }

    private fun render(items: List<CardCandidate>) {
        list.removeAllViews()
        if (items.isEmpty()) return
        for (candidate in items) {
            list.addView(row(candidate))
        }
    }

    private fun row(candidate: CardCandidate): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
        }
        val thumb = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84))
            setBackgroundColor(0xff16213a.toInt())
        }
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { scanner.thumbnail(candidate.photo, 240) }
            if (bytes != null) {
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp != null) thumb.setImageBitmap(bmp)
            }
        }
        row.addView(thumb)

        val texts = TextView(this).apply {
            text = CardHeuristics.formatLine(candidate) + "\n" + candidate.photo.name
            setTextColor(0xffe2e8f0.toInt())
            textSize = 13f
            movementMethod = ScrollingMovementMethod()
            setPadding(dp(10), 0, dp(6), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(texts)

        row.addView(CheckBox(this).apply {
            isChecked = false
            setOnCheckedChangeListener { _, checked ->
                if (checked) marked[candidate.photo.id] = candidate else marked.remove(candidate.photo.id)
                updateDeleteButton()
            }
        })
        return row
    }

    private fun updateDeleteButton() {
        deleteButton.text = if (marked.isEmpty()) "امسح المحدد" else "امسح المحدد (${marked.size})"
        deleteButton.isEnabled = marked.isNotEmpty()
    }

    private fun confirmDelete() {
        val items = marked.values.map { it.photo }
        if (items.isEmpty()) return
        val mb = items.sumOf { it.sizeBytes } / (1024.0 * 1024.0)
        AlertDialog.Builder(this)
            .setTitle("مسح ${items.size} صورة")
            .setMessage("هتمسح ${items.size} صورة (${"%.1f".format(mb)} ميجا). أندرويد هيسألك تأكيد تاني. متأكد؟")
            .setNegativeButton("لا") { d, _ -> d.dismiss() }
            .setPositiveButton("امسح") { d, _ ->
                d.dismiss()
                startActivity(HubRequestActivity.deletePhotosIntent(this, items))
                status.text = "بعد ما تأكد من أندرويد، اضغط تحديث."
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        if (candidates.isNotEmpty() && marked.isNotEmpty()) load()
    }
}
