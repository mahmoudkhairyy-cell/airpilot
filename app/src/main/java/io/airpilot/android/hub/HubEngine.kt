// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.app.AppOpsManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.MediaStore
import android.provider.Settings
import io.airpilot.android.notifications.AirPilotNotificationListener
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Read-mostly engine behind the Hub features: notification digest, mail attachments,
 * photo planning and app planning. Every destructive step is handed back as a
 * PendingIntent the UI must launch, so Android itself asks the user too.
 */
class HubEngine(private val context: Context) {

    // ---------- notifications ----------

    fun digest(filter: String = "", nowMs: Long = System.currentTimeMillis()): String {
        if (!AirPilotNotificationListener.isEnabled(context)) {
            return "قراءة الإشعارات مقفولة. فعّل «إذن الإشعارات» من الإعدادات الأول."
        }
        val raw = AirPilotNotificationListener.listActive(filter, limit = 25)
        if (raw.isEmpty()) return "مفيش إشعارات جديدة."
        val items = raw.map { n ->
            DigestItem(
                app = n.appName,
                sender = n.conversationTitle.ifBlank { n.title }.ifBlank { n.appName },
                text = n.text,
                ageMinutes = ((nowMs - n.postedAtMs) / 60_000L).coerceAtLeast(0L),
                canReply = n.canReply,
            )
        }
        return NotificationDigestText.format(items)
    }

    // ---------- mail attachments ----------

    data class CsvFile(val file: File, val name: String, val sizeBytes: Long, val modifiedMs: Long)

    fun findRecentCsvs(maxAgeHours: Int = 48): List<CsvFile> {
        val cutoff = System.currentTimeMillis() - maxAgeHours.toLong() * 60L * 60L * 1000L
        val roots = buildList {
            runCatching { add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)) }
            runCatching { add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)) }
            runCatching { add(File(Environment.getExternalStorageDirectory(), "BlueMail")) }
            runCatching { add(File(Environment.getExternalStorageDirectory(), "Download/BlueMail")) }
            add(File(context.filesDir, "mail"))
        }
        val found = mutableListOf<CsvFile>()
        for (root in roots.filterNotNull()) {
            if (!root.exists()) continue
            runCatching {
                root.walkTopDown().maxDepth(3).forEach { f ->
                    if (f.isFile && f.name.lowercase().endsWith(".csv") && f.lastModified() >= cutoff) {
                        found += CsvFile(f, f.name, f.length(), f.lastModified())
                    }
                }
            }
        }
        return found.distinctBy { it.file.absolutePath }.sortedByDescending { it.modifiedMs }.take(8)
    }

    fun mailCsvReport(): String {
        val files = findRecentCsvs()
        if (files.isEmpty()) {
            return "مفيش ملف CSV جديد في مجلد التنزيلات آخر ٤٨ ساعة.\n" +
                "افتح بلو ميل على إيميل السي إس في واضغط على المرفق عشان ينزل، وبعدها اطلب مني الملف تاني."
        }
        val sb = StringBuilder("لقيت ${files.size} ملف:\n")
        files.forEach { f ->
            val when_ = SimpleDateFormat("dd MMM HH:mm", Locale.US).format(Date(f.modifiedMs))
            val header = runCatching {
                f.file.bufferedReader().use { r ->
                    val first = r.readLine().orEmpty()
                    val rows = r.lineSequence().take(5000).count()
                    "$when_ · ${f.sizeBytes / 1024} كيلو · ${rows + 1} سطر\n  $first"
                }
            }.getOrNull()
            sb.appendLine("• ${f.name}\n  ${header ?: when_}")
        }
        sb.append("أول ملف جاهز للأخذ: ${files.first().name}")
        return sb.toString().trim()
    }

    // ---------- photos ----------

    fun scanPhotos(limit: Int = 1200): List<PhotoItem> {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
        )
        val out = mutableListOf<PhotoItem>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_ADDED} DESC",
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val taken = c.getLong(3)
                    val added = c.getLong(4) * 1000L
                    out += PhotoItem(
                        id = c.getLong(0),
                        name = c.getString(1).orEmpty(),
                        sizeBytes = c.getLong(2),
                        dateTakenMs = if (taken > 0) taken else added,
                        bucket = c.getString(5).orEmpty(),
                        width = c.getInt(6),
                        height = c.getInt(7),
                    )
                }
            }
        }
        return out
    }

    fun photoPlanReport(): Pair<PhotoPlanner.Plan, String> {
        val items = scanPhotos()
        if (items.isEmpty()) {
            return PhotoPlanner.Plan(emptyList(), emptyList(), emptyList()) to
                "مش قادر أقرا الصور. ادّي التطبيق إذن الصور (والملفات) من الإعدادات."
        }
        val plan = PhotoPlanner.plan(items, System.currentTimeMillis())
        val cardCount = runCatching { CardHeuristics.rank(items).size }.getOrDefault(0)
        val extra = if (cardCount > 0) {
            "\n\n" + cardCount + " صورة ممكن تكون بطاقة أو مستند - افتح شاشة صور البطاقات وراجعها بنفسك."
        } else {
            ""
        }
        return plan to (PhotoPlanner.formatPlan(plan) + extra)
    }

    fun photoDeleteRequest(items: List<PhotoItem>): PendingIntent? {
        if (items.isEmpty()) return null
        val uris = items.map { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.id) }
        return runCatching { MediaStore.createDeleteRequest(context.contentResolver, uris) }.getOrNull()
    }

    /** Moves photos into Pictures/<album> using a MediaStore write request. */
    fun photoMoveRequest(items: List<PhotoItem>, album: String): PendingIntent? {
        if (items.isEmpty()) return null
        val uris = items.map { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.id) }
        return runCatching {
            MediaStore.createWriteRequest(context.contentResolver, uris)
        }.getOrNull()
    }

    /** After the write request is granted, file every photo into Pictures/YYYY-MM. */
    fun applyMonthMove(items: List<PhotoItem>) {
        val cal = java.util.Calendar.getInstance()
        for (item in items) {
            cal.timeInMillis = if (item.dateTakenMs > 0) item.dateTakenMs else System.currentTimeMillis()
            val album = String.format("%04d-%02d", cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1)
            runCatching {
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, item.id)
                val values = android.content.ContentValues().apply {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/$album")
                }
                context.contentResolver.update(uri, values, null, null)
            }
        }
    }

    // ---------- apps ----------

    fun installedApps(): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrDefault(emptyList())
        val usage = usageDaysMap()
        return resolved.map { ri ->
            val pkg = ri.activityInfo.packageName
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
            val isSystem = runCatching {
                (pm.getApplicationInfo(pkg, 0).flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            }.getOrDefault(false)
            AppEntry(
                label = label,
                packageName = pkg,
                category = AppCategories.classify(label, pkg),
                lastUsedDays = usage[pkg],
                isSystem = isSystem,
                favorite = HubStore(context).isFavorite(pkg),
            )
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    private fun usageDaysMap(): Map<String, Int> {
        if (!hasUsageAccess()) return emptyMap()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? android.app.usage.UsageStatsManager
            ?: return emptyMap()
        val now = System.currentTimeMillis()
        val stats = runCatching {
            usm.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_DAILY, now - 90L * 24 * 3600_000, now)
        }.getOrDefault(emptyList())
        val last = mutableMapOf<String, Long>()
        for (s in stats) {
            val prev = last[s.packageName] ?: 0L
            if (s.lastTimeUsed > prev) last[s.packageName] = s.lastTimeUsed
        }
        return last.mapValues { (_, t) -> ((now - t) / (24L * 3600_000)).toInt() }
    }

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
        }.getOrNull()
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun appPlanReport(mode: String = "all"): String {
        val apps = installedApps()
        if (apps.isEmpty()) return "مش قادر أقرا التطبيقات."
        val sb = StringBuilder("عندك ${apps.size} تطبيق.\n")
        when (mode.lowercase()) {
            "unused", "مش مستخدم" -> {
                if (!hasUsageAccess()) {
                    return "محتاج إذن «إحصائيات الاستخدام» عشان أعرف إيه اللي مش بتستخدمه. فعّله من الإعدادات."
                }
                val unused = apps.filter { (it.lastUsedDays ?: 999) >= 60 }.sortedByDescending { it.lastUsedDays ?: 999 }
                if (unused.isEmpty()) return "مفيش تطبيق مش مستخدمه من ٦٠ يوم."
                sb.appendLine("مش مستخدمهم من ٦٠ يوم على الأقل:")
                unused.take(25).forEach { a ->
                    sb.appendLine("• ${a.label} — ${a.lastUsedDays} يوم — ${a.packageName}")
                }
                return sb.toString().trim()
            }
            "favorites", "مفضلة" -> {
                val favs = apps.filter { it.favorite }
                if (favs.isEmpty()) return "لسه مفيش تطبيقات في المفضلة. قول لي «ضيف واتساب للمفضلة»."
                return "المفضلة:\n" + favs.joinToString("\n") { "• ${it.label}" }
            }
            else -> {
                for ((category, list) in AppCategories.group(apps)) {
                    sb.appendLine("\n$category (${list.size}): " + list.take(12).joinToString("، ") { it.label })
                }
                if (!hasUsageAccess()) sb.appendLine("\n(فعّل إحصائيات الاستخدام وأنا أقدر أقولك إيه اللي مش بتستخدمه)")
                return sb.toString().trim()
            }
        }
    }

    fun uninstallIntent(pkg: String): Intent =
        Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun resolvePackage(query: String): AppEntry? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        val apps = installedApps()
        return apps.firstOrNull { it.packageName.equals(q, true) }
            ?: apps.firstOrNull { it.label.lowercase() == q }
            ?: apps.firstOrNull { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
    }

    // ---------- start my day ----------

    fun startMyDay(): String {
        val sb = StringBuilder()
        sb.appendLine("صباح الخير. ملخص الصبح:")
        sb.appendLine()
        sb.appendLine("— الإشعارات —")
        sb.appendLine(digest())
        sb.appendLine()
        sb.appendLine("— الملفات —")
        sb.appendLine(mailCsvReport())
        return sb.toString().trim()
    }

    fun openSettingsIntent(kind: String): Intent = when (kind) {
        "usage" -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        "notifications" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        "all_files" -> Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
        else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
