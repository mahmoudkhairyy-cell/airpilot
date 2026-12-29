// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local-only chat history between the user and the app. Every job result the
 * app produces is written here, so the thread doubles as the log of what the
 * app did and what it said.
 */
class ChatStore(context: Context) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, 1) {

    data class Message(val id: Long, val role: String, val text: String, val ts: Long, val kind: String)

    companion object {
        private const val DB_NAME = "airpilot_chat.db"
        const val ROLE_USER = "user"
        const val ROLE_APP = "app"
        const val KIND_TEXT = "text"
        const val KIND_JOB = "job"
        private const val MAX_ROWS = 500
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, role TEXT NOT NULL, " +
                "text TEXT NOT NULL, ts INTEGER NOT NULL, kind TEXT NOT NULL DEFAULT 'text')",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun append(role: String, text: String, kind: String = KIND_TEXT): Long {
        val clean = text.trim()
        if (clean.isEmpty()) return -1
        val values = ContentValues().apply {
            put("role", role)
            put("text", clean)
            put("ts", System.currentTimeMillis())
            put("kind", kind)
        }
        val id = writableDatabase.insert("messages", null, values)
        runCatching {
            writableDatabase.execSQL(
                "DELETE FROM messages WHERE id NOT IN (SELECT id FROM messages ORDER BY id DESC LIMIT $MAX_ROWS)",
            )
        }
        return id
    }

    fun recent(limit: Int = 200): List<Message> {
        val out = mutableListOf<Message>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT id, role, text, ts, kind FROM messages ORDER BY id DESC LIMIT $limit",
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    out += Message(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getString(4))
                }
            }
        }
        return out.asReversed()
    }

    fun clear() {
        runCatching { writableDatabase.delete("messages", null, null) }
    }
}
