// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android

import io.airpilot.android.hub.CardHeuristics
import io.airpilot.android.hub.PhotoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardHeuristicsTest {
    private fun photo(
        id: Long,
        name: String,
        w: Int = 4000,
        h: Int = 3000,
        bucket: String = "Camera",
        size: Long = 2_000_000,
        taken: Long = 1_700_000_000_000L,
    ) = PhotoItem(id, name, size, taken, bucket, w, h)

    @Test
    fun keywordPhotoIsACandidate() {
        val items = listOf(photo(1, "ID_card_front.jpg", w = 4000, h = 2500))
        val found = CardHeuristics.rank(items)
        assertEquals(1, found.size)
        assertEquals(1L, found.first().photo.id)
        assertTrue(found.first().reasons.isNotEmpty())
    }

    @Test
    fun arabicKeywordWorks() {
        val items = listOf(photo(2, "بطاقة الرقم القومي.jpg", w = 4032, h = 3024))
        assertEquals(1, CardHeuristics.rank(items).size)
    }

    @Test
    fun plainCameraPhotoIsNotACandidate() {
        val items = listOf(photo(3, "IMG_20261201_120000.jpg", w = 4000, h = 3000))
        assertTrue(CardHeuristics.rank(items).isEmpty())
    }

    @Test
    fun cardAspectAloneIsNotEnoughButWithSameSessionIs() {
        val solo = listOf(photo(4, "IMG_1.jpg", w = 4000, h = 2500))
        assertTrue(CardHeuristics.rank(solo).isEmpty())
        val pair = listOf(
            photo(5, "IMG_1.jpg", w = 4000, h = 2500, taken = 1_700_000_000_000L),
            photo(6, "IMG_2.jpg", w = 4000, h = 2500, taken = 1_700_000_060_000L),
        )
        assertEquals(2, CardHeuristics.rank(pair).size)
    }

    @Test
    fun aspectRatioHandlesPortraitAndInvalid() {
        assertEquals(1.6, CardHeuristics.aspectRatio(photo(7, "x", w = 1600, h = 1000)), 0.001)
        assertEquals(0.0, CardHeuristics.aspectRatio(photo(8, "y", w = 0, h = 0)), 0.001)
    }
}
