// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

/**
 * Pure-Kotlin formatting and planning helpers for the AirPilot Hub
 * (notifications digest, photo plan, app grouping). Kept free of Android
 * imports so the logic is unit-testable on the JVM.
 */

data class DigestItem(
    val app: String,
    val sender: String,
    val text: String,
    val ageMinutes: Long,
    val canReply: Boolean,
)

object NotificationDigestText {
    private val WORK_HINTS = listOf("mail", "gmail", "outlook", "easilydo", "orange", "teams", "slack")
    private val CHAT_HINTS = listOf("whatsapp", "telegram", "messenger", "signal", "sms", "رسائل", "واتس")

    fun bucketOf(appName: String, packageName: String): String {
        val hay = "$appName $packageName".lowercase()
        return when {
            WORK_HINTS.any { it in hay } -> "work"
            CHAT_HINTS.any { it in hay } -> "chat"
            else -> "other"
        }
    }

    fun ageLabel(ageMinutes: Long): String = when {
        ageMinutes < 1 -> "دلوقتي"
        ageMinutes < 60 -> "من ${ageMinutes} دقيقة"
        ageMinutes < 60 * 24 -> "من ${ageMinutes / 60} ساعة"
        else -> "من ${ageMinutes / (60 * 24)} يوم"
    }

    /** Grouped Arabic digest. Empty string when there is nothing to report. */
    fun format(items: List<DigestItem>, maxLines: Int = 12): String {
        if (items.isEmpty()) return ""
        val groups = items.groupBy { it.app }.toList().sortedByDescending { it.second.size }
        val sb = StringBuilder()
        var lines = 0
        for ((app, group) in groups) {
            if (lines >= maxLines) break
            val head = if (group.size > 1) "$app (${group.size})" else app
            sb.appendLine(head)
            for (item in group.sortedBy { it.ageMinutes }.take(3)) {
                if (lines >= maxLines) break
                val sender = item.sender.ifBlank { item.app }
                val snippet = item.text.replace('\n', ' ').trim().take(90)
                sb.appendLine("• $sender ${ageLabel(item.ageMinutes)}: $snippet")
                lines++
            }
        }
        return sb.toString().trim()
    }
}

data class PhotoItem(
    val id: Long,
    val name: String,
    val sizeBytes: Long,
    val dateTakenMs: Long,
    val bucket: String,
    val width: Int,
    val height: Int,
)

object PhotoPlanner {
    data class Plan(
        val duplicates: List<List<PhotoItem>>,
        val screenshots: List<PhotoItem>,
        val tiny: List<PhotoItem>,
    ) {
        val duplicateExtras: List<PhotoItem> get() = duplicates.flatMap { it.drop(1) }
        val deletable: List<PhotoItem> get() = (duplicateExtras + screenshots + tiny).distinctBy { it.id }
        val deletableBytes: Long get() = deletable.sumOf { it.sizeBytes }
        val isEmpty: Boolean get() = deletable.isEmpty()
    }

    fun isScreenshot(item: PhotoItem): Boolean {
        val name = item.name.lowercase()
        val bucket = item.bucket.lowercase()
        return name.startsWith("screenshot") || name.startsWith("screen_") ||
            "screenshot" in bucket || "screenshots" in bucket || bucket.contains("لقطة")
    }

    /**
     * Duplicates: same byte size and taken within 5 seconds of each other.
     * Screenshots: older than [screenshotMinAgeDays].
     * Tiny: files under [tinyBytes] (failed exports, stickers, 0-byte leftovers).
     */
    fun plan(
        items: List<PhotoItem>,
        nowMs: Long,
        screenshotMinAgeDays: Int = 30,
        tinyBytes: Long = 30_000L,
    ): Plan {
        val duplicates = items
            .filter { it.sizeBytes > 0 && it.dateTakenMs > 0 }
            .groupBy { it.sizeBytes to (it.dateTakenMs / 5_000L) }
            .values
            .filter { it.size >= 2 }
            .map { group -> group.sortedBy { it.dateTakenMs } }
            .sortedByDescending { it.size }

        val duplicateIds = duplicates.flatten().map { it.id }.toSet()
        val ageCutoff = nowMs - screenshotMinAgeDays.toLong() * 24L * 60L * 60L * 1000L
        val screenshots = items.filter { it.id !in duplicateIds && isScreenshot(it) && it.dateTakenMs in 1 until ageCutoff }
        val tiny = items.filter {
            it.id !in duplicateIds && it.sizeBytes in 1 until tinyBytes && it.dateTakenMs < ageCutoff
        }
        return Plan(duplicates, screenshots, tiny)
    }

    fun formatPlan(plan: Plan): String {
        if (plan.isEmpty) return "مفيش صور مكررة ولا لقطات شاشة قديمة ولا ملفات صغيرة. الصور نضيفة."
        val mb = plan.deletableBytes / (1024.0 * 1024.0)
        val sb = StringBuilder()
        if (plan.duplicates.isNotEmpty()) {
            sb.appendLine("صور مكررة: ${plan.duplicateExtras.size} نسخة زيادة في ${plan.duplicates.size} مجموعة")
        }
        if (plan.screenshots.isNotEmpty()) sb.appendLine("لقطات شاشة قديمة: ${plan.screenshots.size}")
        if (plan.tiny.isNotEmpty()) sb.appendLine("صور صغيرة جدا: ${plan.tiny.size}")
        sb.append("المجموع ${plan.deletable.size} ملف، حوالي ${"%.1f".format(mb)} ميجا.")
        return sb.toString()
    }
}

data class AppEntry(
    val label: String,
    val packageName: String,
    val category: String,
    val lastUsedDays: Int? = null,
    val isSystem: Boolean = false,
    val favorite: Boolean = false,
)

object AppCategories {
    val ORDER = listOf("شغل", "تواصل", "سوشيال", "صور وفيديو", "بنك وفلوس", "ترفيه", "أدوات", "تانية")

    private val RULES: List<Pair<String, List<String>>> = listOf(
        "شغل" to listOf(
            "easilydo", "mail", "outlook", "gmail", "teams", "slack", "zoom", "calendar",
            "drive", "sheets", "docs", "notion", "excel", "word", "orange", "linkedin", "keep",
        ),
        "تواصل" to listOf(
            "whatsapp", "telegram", "messenger", "signal", "viber", "imo", "botim", "discord",
            "sms", "dialer", "phone", "contacts", "truecaller",
        ),
        "سوشيال" to listOf(
            "facebook", "instagram", "tiktok", "twitter", "snapchat", "threads", "youtube", "reddit",
        ),
        "صور وفيديو" to listOf(
            "photos", "gallery", "camera", "video", "editor", "snapseed", "capcut", "picsart",
            "canva", "lightroom", "inshot",
        ),
        "بنك وفلوس" to listOf(
            "bank", "wallet", "cash", "fawry", "instapay", "vodafone", "etisalat", "binance", "paypal",
        ),
        "ترفيه" to listOf(
            "netflix", "spotify", "shahid", "anghami", "prime", "disney", "pubg", "freefire", "ludo",
            "game", "games",
        ),
        "أدوات" to listOf(
            "settings", "files", "calculator", "clock", "weather", "compass", "flashlight", "scanner",
            "translate", "notes", "recorder",
        ),
    )

    fun classify(label: String, packageName: String): String {
        val hay = "$label $packageName".lowercase()
        for ((category, needles) in RULES) {
            if (needles.any { it in hay }) return category
        }
        return "تانية"
    }

    fun group(entries: List<AppEntry>): List<Pair<String, List<AppEntry>>> {
        val byCategory = entries.groupBy { it.category }
        return ORDER.mapNotNull { key -> byCategory[key]?.let { key to it.sortedBy { it.label.lowercase() } } }
    }
}
