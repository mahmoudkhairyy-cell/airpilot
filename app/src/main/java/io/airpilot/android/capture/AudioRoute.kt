// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.capture

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager

/**
 * Keeps AirPilot's voice on the loudspeaker.
 *
 * Two things used to push it into the earpiece: playback tagged
 * USAGE_VOICE_COMMUNICATION, and a VOICE_COMMUNICATION microphone source that
 * flips the phone into communication routing. We use assistant/speech
 * attributes on the media path, a recognition microphone source, and we put
 * AudioManager back into MODE_NORMAL instead of touching the speakerphone.
 */
object AudioRoute {
    fun assistantAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    fun ensureNormalMode(context: Context) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        runCatching {
            if (am.mode != AudioManager.MODE_NORMAL) {
                am.mode = AudioManager.MODE_NORMAL
            }
        }
    }
}
