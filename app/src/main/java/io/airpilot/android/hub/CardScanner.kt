// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import io.airpilot.android.providers.ProviderStore
import io.airpilot.android.providers.VisionProviderFactory
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Finds card/document photo candidates. Local heuristics always run and work
 * with no network at all; the optional vision pass only refines the list when
 * a provider key is configured, and is skipped silently otherwise.
 */
class CardScanner(private val context: Context) {

    fun localCandidates(photos: List<PhotoItem> = HubEngine(context).scanPhotos(2000)): List<CardCandidate> =
        CardHeuristics.rank(photos)

    fun hasVisionKey(): Boolean = runCatching {
        ProviderStore(context).load().effectiveVisionKey().isNotBlank()
    }.getOrDefault(false)

    /** Asks the configured model about one thumbnail. null when it cannot answer. */
    suspend fun looksLikeCard(item: PhotoItem): Boolean? {
        val jpeg = thumbnail(item, 384) ?: return null
        return runCatching {
            val config = ProviderStore(context).load()
            if (config.effectiveVisionKey().isBlank()) return null
            val provider = VisionProviderFactory.create(config)
            val answer = provider.generateText(
                systemPrompt = "You are a photo classifier. Answer with one word only: YES or NO.",
                userPrompt = "Does this photo show a physical card or document - national ID card, driving licence, " +
                    "passport page, bank card, or a scan of one? Answer YES or NO only.",
                screenshotJpeg = jpeg,
                maxOutputTokens = 4,
            )
            answer.trim().uppercase().startsWith("YES")
        }.getOrNull()
    }

    fun thumbnail(item: PhotoItem, maxPx: Int): ByteArray? = runCatching {
        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, item.id)
        val bmp: Bitmap? = if (Build.VERSION.SDK_INT >= 29) {
            context.contentResolver.loadThumbnail(uri, Size(maxPx, maxPx), null)
        } else {
            context.contentResolver.openInputStream(uri)?.use { input: InputStream ->
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeStream(input, null, opts)
            }
        }
        bmp?.let { b ->
            ByteArrayOutputStream().use { out ->
                b.compress(Bitmap.CompressFormat.JPEG, 70, out)
                out.toByteArray()
            }
        }
    }.getOrNull()
}
