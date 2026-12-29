// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android

import io.airpilot.android.hub.DailyOrders
import io.airpilot.android.routines.RoutineExecutor
import io.airpilot.android.routines.RoutineStep
import io.airpilot.android.routines.RoutineStepType
import io.airpilot.android.routines.SavedRoutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DailyOrdersTest {

    @Test
    fun promptRoundTrip() {
        assertEquals("hub:digest", DailyOrders.promptFor("digest"))
        assertEquals("digest", DailyOrders.jobOf("hub:digest"))
        assertEquals("day", DailyOrders.jobOf("  hub:day "))
        assertNull(DailyOrders.jobOf("routine:work"))
        assertNull(DailyOrders.jobOf("hub:unknown-job"))
    }

    @Test
    fun labelsAreHuman() {
        assertEquals("ملخص الإشعارات", DailyOrders.labelOf("digest"))
        assertEquals("خطة الصور", DailyOrders.labelOf("photos"))
    }

    @Test
    fun riskyReplayStepsAreDetected() {
        val safe = SavedRoutine(
            name = "Open mail",
            steps = listOf(
                RoutineStep(type = RoutineStepType.OPEN_APP, arg1 = "Blue Mail"),
                RoutineStep(type = RoutineStepType.TAP_UI, arg1 = "Inbox"),
            ),
        )
        assertNull(RoutineExecutor.firstRiskyStep(safe))

        val risky = SavedRoutine(
            name = "Delete a photo",
            steps = listOf(
                RoutineStep(type = RoutineStepType.TAP_UI, arg1 = "Delete"),
            ),
        )
        assertNotNull(RoutineExecutor.firstRiskyStep(risky))
    }
}
