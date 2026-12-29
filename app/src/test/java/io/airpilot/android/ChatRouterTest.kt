// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android

import io.airpilot.android.hub.ChatRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatRouterTest {
    @Test
    fun routesArabicJobRequests() {
        assertEquals("digest", ChatRouter.route("لخص الإشعارات"))
        assertEquals("day", ChatRouter.route("ابدأ يومي"))
        assertEquals("mail", ChatRouter.route("هات ملف السي اس في"))
        assertEquals("photos", ChatRouter.route("رتب الصور"))
        assertEquals("apps", ChatRouter.route("التطبيقات"))
    }

    @Test
    fun ignoresFreeFormQuestions() {
        assertNull(ChatRouter.route("إيه رأيك في الفون الجديد؟"))
        assertNull(ChatRouter.route("   "))
    }

    @Test
    fun dayWinsOverDigestWhenBothWordsAppear() {
        assertEquals("day", ChatRouter.route("ابدأ يومي ولخص الإشعارات"))
    }
}
