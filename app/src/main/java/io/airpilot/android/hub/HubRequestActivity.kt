// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import java.util.Calendar

/**
 * Invisible helper activity that fires the Android system dialog for
 * MediaStore delete / write requests (the OS only accepts those from an
 * activity). Our own confirmation already happened before this opens.
 */
class HubRequestActivity : Activity() {
    companion object {
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_IDS = "ids"
        private const val KIND_DELETE = "delete_photos"
        private const val KIND_ORGANIZE = "organize_photos"
        private const val REQ = 4102

        fun deletePhotosIntent(context: Context, items: List<PhotoItem>): Intent =
            Intent(context, HubRequestActivity::class.java)
                .putExtra(EXTRA_KIND, KIND_DELETE)
                .putExtra(EXTRA_IDS, items.map { it.id }.toLongArray())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)

        fun organizeIntent(context: Context, ids: List<Long>): Intent =
            Intent(context, HubRequestActivity::class.java)
                .putExtra(EXTRA_KIND, KIND_ORGANIZE)
                .putExtra(EXTRA_IDS, ids.toLongArray())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }

    private var engine: HubEngine? = null
    private var pendingItems: List<PhotoItem> = emptyList()
    private var kind: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = intent.getStringExtra(EXTRA_KIND).orEmpty()
        val ids = intent.getLongArrayExtra(EXTRA_IDS)?.toSet().orEmpty()
        engine = HubEngine(this)
        pendingItems = engine!!.scanPhotos().filter { it.id in ids }
        if (pendingItems.isEmpty()) {
            finishWith("مفيش صور محددة.")
            return
        }
        when (kind) {
            KIND_DELETE -> {
                val pi = engine!!.photoDeleteRequest(pendingItems)
                if (pi == null) finishWith("مش قادر أطلب المسح.") else startForResult(pi.intentSender)
            }
            KIND_ORGANIZE -> {
                val pi = engine!!.photoMoveRequest(pendingItems, "months")
                if (pi == null) finishWith("مش قادر أطلب الترتيب.") else startForResult(pi.intentSender)
            }
            else -> finishWith("طلب غير معروف.")
        }
    }

    private fun startForResult(sender: android.content.IntentSender) {
        runCatching { startIntentSenderForResult(sender, REQ, null, 0, 0, 0) }
            .onFailure { finishWith("أندرويد رفض الطلب: ${it.message}") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ) return
        val granted = resultCode == RESULT_OK
        when {
            !granted -> finishWith("تمام، ممسحتش حاجة.")
            kind == KIND_DELETE -> finishWith("اتمسح ${pendingItems.size} صورة.")
            kind == KIND_ORGANIZE -> {
                engine?.applyMonthMove(pendingItems)
                finishWith("اتظبطت ${pendingItems.size} صورة في ألبومات بالشهر.")
            }
        }
    }

    private fun finishWith(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        finish()
    }

    fun monthAlbumOf(dateMs: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = if (dateMs > 0) dateMs else System.currentTimeMillis() }
        return String.format("%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
    }
}
