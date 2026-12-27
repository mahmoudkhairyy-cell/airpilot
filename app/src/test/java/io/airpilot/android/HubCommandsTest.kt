// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android

import io.airpilot.android.agent.AgentAction
import io.airpilot.android.agent.InstantCommands
import org.junit.Assert.assertEquals
import org.junit.Test

class HubCommandsTest {
    @Test
    fun digestPhrases() {
        assertEquals(listOf(AgentAction.NotificationDigest()), InstantCommands.match("لخص الإشعارات"))
        assertEquals(listOf(AgentAction.NotificationDigest()), InstantCommands.match("إيه الجديد"))
        assertEquals(listOf(AgentAction.NotificationDigest()), InstantCommands.match("الاشعارات"))
    }

    @Test
    fun mailCsvPhrases() {
        assertEquals(listOf(AgentAction.MailCsvReport), InstantCommands.match("هات ملف السي اس في"))
        assertEquals(listOf(AgentAction.MailCsvReport), InstantCommands.match("نزل csv"))
    }

    @Test
    fun photoPhrases() {
        assertEquals(listOf(AgentAction.PhotoCleanup("duplicates")), InstantCommands.match("امسح الصور المكررة"))
        assertEquals(listOf(AgentAction.PhotoPlan("plan")), InstantCommands.match("رتّب الصور"))
    }

    @Test
    fun appPhrasesAndDrawerRegression() {
        assertEquals(listOf(AgentAction.AppPlan("all")), InstantCommands.match("التطبيقات"))
        assertEquals(listOf(AgentAction.PressKey("app_drawer")), InstantCommands.match("افتح التطبيقات"))
    }

    @Test
    fun startMyDayPhrase() {
        assertEquals(listOf(AgentAction.StartMyDay), InstantCommands.match("ابدأ يومي"))
        assertEquals(listOf(AgentAction.StartMyDay), InstantCommands.match("هيا نبدأ الشغل"))
    }
}
