// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.content.Context

/** Small preference store for Hub choices (favorites, last plan, toggles). */
class HubStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("airpilot_hub", Context.MODE_PRIVATE)

    fun favorites(): Set<String> = prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()

    fun isFavorite(pkg: String): Boolean = pkg in favorites()

    fun toggleFavorite(pkg: String): Boolean {
        val current = favorites().toMutableSet()
        val added = if (current.contains(pkg)) {
            current.remove(pkg)
            false
        } else {
            current.add(pkg)
            true
        }
        prefs.edit().putStringSet("favorites", current).apply()
        return added
    }
}
