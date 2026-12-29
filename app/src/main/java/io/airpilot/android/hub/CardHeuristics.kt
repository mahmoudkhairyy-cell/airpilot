// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

/**
 * Pure-Kotlin scoring for "is this photo probably a card or a document?"
 * (national ID front/back, driving licence, passport page, bank card).
 *
 * The score is only a candidate filter: the user always sees the list and
 * marks what to delete himself. Nothing here ever deletes or auto-selects.
 */
data class CardCandidate(
    val photo: PhotoItem,
    val score: Int,
    val reasons: List<String>,
)

object CardHeuristics {
    const val THRESHOLD = 35

    private val KEYWORDS = listOf(
        "id card", "national", "passport", "licence", "license", "id_", "scan", "document", "doc_",
        "بطاق", "رخص", "جواز", "قومي", "شخصية", "مستند", "كارنيه",
    )
    private val DOC_BUCKETS = listOf("scan", "scanner", "document", "documents", "card", "cards", "بطاق", "مستند")

    fun aspectRatio(photo: PhotoItem): Double {
        if (photo.width <= 0 || photo.height <= 0) return 0.0
        val longSide = maxOf(photo.width, photo.height).toDouble()
        val shortSide = minOf(photo.width, photo.height).toDouble()
        if (shortSide <= 0.0) return 0.0
        return longSide / shortSide
    }

    private fun haystack(photo: PhotoItem): String = (photo.name + " " + photo.bucket).lowercase()

    fun score(photo: PhotoItem, sameSessionPeers: Int): Pair<Int, List<String>> {
        var score = 0
        val reasons = mutableListOf<String>()
        val hay = haystack(photo)

        val keyword = KEYWORDS.firstOrNull { it in hay }
        if (keyword != null) {
            score += 40
            reasons += "الاسم أو الألبوم فيه «$keyword»"
        }

        val ratio = aspectRatio(photo)
        if (ratio in 1.35..1.80) {
            score += 20
            reasons += "أبعادها قريبة من البطاقة (١.٦:١)"
        }

        if (DOC_BUCKETS.any { it in photo.bucket.lowercase() }) {
            score += 15
            reasons += "في ألبوم مستندات أو سكانر"
        }

        if (sameSessionPeers > 0) {
            score += 10
            reasons += "متصورة مع صور تانية في نفس الوقت"
        }

        if (photo.sizeBytes in 400_000L..12_000_000L) {
            score += 5
        }
        return score to reasons
    }

    /** Ranks the gallery; returns only candidates at or above [THRESHOLD]. */
    fun rank(photos: List<PhotoItem>): List<CardCandidate> {
        val sorted = photos.sortedBy { it.dateTakenMs }
        val peers = HashMap<Long, Int>()
        for (i in sorted.indices) {
            var count = 0
            val t = sorted[i].dateTakenMs
            var j = i - 1
            while (j >= 0 && t - sorted[j].dateTakenMs <= 10 * 60 * 1000L) {
                count++
                j--
            }
            var k = i + 1
            while (k < sorted.size && sorted[k].dateTakenMs - t <= 10 * 60 * 1000L) {
                count++
                k++
            }
            peers[sorted[i].id] = count
        }
        return photos.mapNotNull { photo ->
            val (score, reasons) = score(photo, peers[photo.id] ?: 0)
            if (score >= THRESHOLD) CardCandidate(photo, score, reasons) else null
        }.sortedByDescending { it.photo.dateTakenMs }
    }

    fun formatLine(candidate: CardCandidate): String {
        val mb = candidate.photo.sizeBytes / (1024.0 * 1024.0)
        val date = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US)
            .format(java.util.Date(candidate.photo.dateTakenMs))
        val why = candidate.reasons.take(2).joinToString(" · ")
        return "$date · ${"%.1f".format(mb)} ميجا · $why"
    }
}
