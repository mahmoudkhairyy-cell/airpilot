// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.content.Context
import io.airpilot.android.providers.ProviderStore
import io.airpilot.android.providers.VisionProviderFactory

/**
 * Turns a chat message into an answer. Local jobs run with no network at all;
 * free-form questions use the configured model and say plainly when no key is
 * configured instead of failing silently.
 */
class ChatBrain(private val context: Context) {
    private val engine = HubEngine(context)

    private val systemPrompt: String = listOf(
        "You are AirPilot Hub, a small assistant inside the user's phone app.",
        "Answer in short Egyptian Arabic, two or three sentences at most.",
        "Local jobs you can request: digest, mail, photos, apps, day.",
        "If the user asks for one of those jobs, reply with only this JSON:",
        "{\"job\":\"digest\"} or {\"job\":\"mail\"} or {\"job\":\"photos\"} or {\"job\":\"apps\"} or {\"job\":\"day\"}.",
        "Never claim you deleted, sent or changed anything yourself.",
    ).joinToString("\n")

    fun hasModel(): Boolean = runCatching {
        ProviderStore(context).load().effectiveVisionKey().isNotBlank()
    }.getOrDefault(false)

    fun runLocalJob(name: String): String? = when (name) {
        "digest" -> engine.digest()
        "mail" -> engine.mailCsvReport()
        "photos" -> engine.photoPlanReport().second
        "apps" -> engine.appPlanReport("all")
        "day" -> engine.startMyDay()
        else -> null
    }

    private val excelWords = Regex("(اكسل|إكسل|excel|شيت|شيتة|شيتات)", RegexOption.IGNORE_CASE)

    private fun excelTerm(text: String): String? {
        if (!excelWords.containsMatchIn(text)) return null
        val afterAbout = Regex("(?:عن|على|علي|في)" + " " + "(.+)").find(text)?.groupValues?.get(1)
        val cleaned = (afterAbout ?: text)
            .replace(excelWords, "")
            .replace("ابحث", "")
            .replace("دور", "")
            .trim()
        return cleaned.ifBlank { null }
    }

    suspend fun reply(userText: String): String {
        excelTerm(userText)?.let { term ->
            return ExcelSearch(context).search(term)
        }
        val local = localJobFor(userText)
        if (local != null) return runLocalJob(local).orEmpty()
        if (!hasModel()) {
            return "محتاج مفتاح جيميناي عشان أرد على الكلام الحر. المهام الجاهزة شغالة من غير نت: " +
                "لخص الإشعارات، هات ملف السي اس في، رتب الصور، التطبيقات، ابدأ يومي."
        }
        return runCatching {
            val config = ProviderStore(context).load()
            val provider = VisionProviderFactory.create(config)
            val answer = provider.generateText(systemPrompt, userText, null, 400).trim()
            val job = extractJob(answer)
            if (job != null) runLocalJob(job).orEmpty() else answer
        }.getOrElse { err ->
            "مش قادر أوصل للموديل دلوقتي. جرّب المهام الجاهزة من غير نت."
        }
    }

    fun localJobFor(text: String): String? = ChatRouter.route(text)

    private fun extractJob(answer: String): String? {
        val m = Regex("\"job\"\\s*:\\s*\"([a-z]+)\"").find(answer) ?: return null
        return m.groupValues[1]
    }
}
