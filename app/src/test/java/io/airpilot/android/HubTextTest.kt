// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android

import io.airpilot.android.hub.AppCategories
import io.airpilot.android.hub.AppEntry
import io.airpilot.android.hub.DigestItem
import io.airpilot.android.hub.NotificationDigestText
import io.airpilot.android.hub.PhotoItem
import io.airpilot.android.hub.PhotoPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HubTextTest {
    @Test
    fun digestGroupsByAppAndReportsCounts() {
        val items = listOf(
            DigestItem("WhatsApp", "أحمد", "جاهز بكرة؟", 5, true),
            DigestItem("WhatsApp", "سارة", "ابعتلي الملف", 12, true),
            DigestItem("Gmail", "Orange", "تقرير الأسبوع", 90, false),
        )
        val text = NotificationDigestText.format(items)
        assertTrue(text.contains("WhatsApp (2)"))
        assertTrue(text.contains("Gmail"))
        assertTrue(text.contains("من 1 ساعة"))
    }

    @Test
    fun emptyDigestIsEmpty() {
        assertEquals("", NotificationDigestText.format(emptyList()))
    }

    @Test
    fun duplicatePlanKeepsOneCopyAndFlagsScreenshots() {
        val now = 1_700_000_000_000L
        val items = listOf(
            PhotoItem(1, "IMG_1.jpg", 2_000_000, now - 1000, "Camera", 4000, 3000),
            PhotoItem(2, "IMG_1(1).jpg", 2_000_000, now - 2000, "Camera", 4000, 3000),
            PhotoItem(3, "Screenshot_20250101.png", 300_000, now - 60L * 24 * 3600_000, "Screenshots", 1080, 2400),
            PhotoItem(4, "IMG_9.jpg", 1_500_000, now - 5000, "Camera", 4000, 3000),
        )
        val plan = PhotoPlanner.plan(items, now)
        assertEquals(1, plan.duplicates.size)
        assertEquals(listOf(1L), plan.duplicateExtras.map { it.id })
        assertEquals(listOf(3L), plan.screenshots.map { it.id })
        assertEquals(2, plan.deletable.size)
        assertFalse(plan.isEmpty)
    }

    @Test
    fun freshScreenshotIsNotDeleted() {
        val now = 1_700_000_000_000L
        val items = listOf(PhotoItem(7, "Screenshot_now.png", 400_000, now - 3600_000, "Screenshots", 1080, 2400))
        assertTrue(PhotoPlanner.plan(items, now).isEmpty)
    }

    @Test
    fun appsAreClassifiedIntoArabicGroups() {
        assertEquals("شغل", AppCategories.classify("Blue Mail", "com.easilydo.mail"))
        assertEquals("تواصل", AppCategories.classify("WhatsApp", "com.whatsapp"))
        assertEquals("سوشيال", AppCategories.classify("TikTok", "com.zhiliaoapp.musically"))
        val grouped = AppCategories.group(
            listOf(
                AppEntry("WhatsApp", "com.whatsapp", "تواصل"),
                AppEntry("Blue Mail", "com.easilydo.mail", "شغل"),
            ),
        )
        assertEquals(listOf("شغل", "تواصل"), grouped.map { it.first })
    }
}
