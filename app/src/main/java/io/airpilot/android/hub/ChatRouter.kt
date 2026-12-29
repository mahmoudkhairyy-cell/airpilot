// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

/** Pure routing of a chat sentence to a local job, so it works with no network. */
object ChatRouter {
    private val DAY = Regex("(ابدأ يومي|ملخص الصبح|يومي)")
    private val DIGEST = Regex("(الإشعارات|الاشعارات|إشعارات|اشعارات|إيه الجديد|ايه الجديد)")
    private val MAIL = Regex("(csv|السي اس في|ملف الايميل|المرفق)", RegexOption.IGNORE_CASE)
    private val PHOTOS = Regex("(الصور|صور)")
    private val APPS = Regex("(التطبيقات|الابلكيشن|ابليكيشن)")

    fun route(text: String): String? {
        val t = text.trim()
        if (t.isEmpty()) return null
        return when {
            DAY.containsMatchIn(t) -> "day"
            DIGEST.containsMatchIn(t) -> "digest"
            MAIL.containsMatchIn(t) -> "mail"
            PHOTOS.containsMatchIn(t) -> "photos"
            APPS.containsMatchIn(t) -> "apps"
            else -> null
        }
    }
}
