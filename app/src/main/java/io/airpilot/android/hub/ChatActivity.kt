// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Chat with the app. Text or voice in, answers and job results out, all kept
 * in a local thread that doubles as the history of what the app did.
 */
class ChatActivity : Activity() {
    private lateinit var store: ChatStore
    private lateinit var brain: ChatBrain
    private lateinit var thread: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var sendButton: Button
    private lateinit var micButton: Button
    private var recognizer: SpeechRecognizer? = null
    private val scope = CoroutineScope(Dispatchers.Main)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ChatStore(this)
        brain = ChatBrain(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff0b1220.toInt())
            setPadding(dp(12), dp(24), dp(12), dp(10))
        }
        root.addView(TextView(this).apply {
            text = "المحادثة"
            setTextColor(0xffe2e8f0.toInt())
            textSize = 20f
        })
        root.addView(TextView(this).apply {
            text = if (brain.hasModel()) "اكتب أو اتكلم" else "من غير مفتاح جيميناي: المهام الجاهزة بس"
            setTextColor(0xff64748b.toInt())
            textSize = 12f
            setPadding(0, dp(2), 0, dp(8))
        })

        thread = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        scroll = ScrollView(this)
        scroll.addView(thread)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        input = EditText(this).apply {
            hint = "اكتب هنا"
            setTextColor(0xffe2e8f0.toInt())
            setHintTextColor(0xff64748b.toInt())
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        bar.addView(input)
        micButton = Button(this).apply {
            text = "🎤"
            setOnClickListener { startVoice() }
        }
        bar.addView(micButton)
        sendButton = Button(this).apply {
            text = "ابعت"
            setOnClickListener { send(input.text.toString()) }
        }
        bar.addView(sendButton)
        root.addView(bar)
        setContentView(root)

        render()
    }

    private fun render() {
        thread.removeAllViews()
        val messages = store.recent(120)
        if (messages.isEmpty()) {
            addBubble("app", "أهلاً. اطلب مني: لخص الإشعارات، هات ملف السي اس في، رتب الصور، التطبيقات، ابدأ يومي.", false)
        } else {
            val fmt = SimpleDateFormat("HH:mm", Locale.US)
            for (m in messages) {
                addBubble(m.role, m.text, m.role == ChatStore.ROLE_USER, fmt.format(Date(m.ts)))
            }
        }
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun addBubble(role: String, text: String, fromUser: Boolean, time: String? = null) {
        val label = if (fromUser) "أنا" else "التطبيق"
        val bubble = TextView(this).apply {
            this.text = if (time != null) "$text\n$time" else text
            setTextColor(0xffe2e8f0.toInt())
            textSize = 14f
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(if (fromUser) 0xff1d4ed8.toInt() else 0xff16213a.toInt())
                cornerRadius = dp(14).toFloat()
                setStroke(1, if (fromUser) 0xff3b82f6.toInt() else 0xff22d3ee.toInt())
            }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (fromUser) Gravity.END else Gravity.START
            setPadding(0, dp(4), 0, dp(4))
        }
        row.addView(TextView(this).apply {
            this.text = label
            setTextColor(0xff64748b.toInt())
            textSize = 10f
        })
        row.addView(bubble, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { if (fromUser) gravity = Gravity.END })
        thread.addView(row)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        input.setText("")
        store.append(ChatStore.ROLE_USER, clean)
        addBubble("user", clean, true)
        val thinking = TextView(this).apply {
            this.text = "بشتغل…"
            setTextColor(0xff93c5fd.toInt())
            textSize = 12f
        }
        thread.addView(thinking)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
        scope.launch {
            val answer = withContext(Dispatchers.IO) { runCatching { brain.reply(clean) }.getOrElse { "حصل خطأ." } }
            thread.removeView(thinking)
            store.append(ChatStore.ROLE_APP, answer, ChatStore.KIND_JOB)
            addBubble("app", answer, false)
        }
    }

    private fun startVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 91)
            return
        }
        val rec = recognizer ?: runCatching { SpeechRecognizer.createSpeechRecognizer(this) }.getOrNull()
        recognizer = rec
        if (rec == null) {
            addBubble("app", "التحويل الصوتي مش متاح على الجهاز.", false)
            return
        }
        rec.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (text.isNotBlank()) runOnUiThread { send(text) }
            }
            override fun onError(error: Int) {
                runOnUiThread { addBubble("app", "مسمعتش. جرّب تاني.", false) }
            }
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { rec.startListening(intent) }
            .onFailure { addBubble("app", "مش قادر أفتح المايك.", false) }
    }

    override fun onDestroy() {
        runCatching { recognizer?.destroy() }
        recognizer = null
        super.onDestroy()
    }
}
