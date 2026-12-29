// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.content.Context
import io.airpilot.android.scheduler.LockPolicy
import io.airpilot.android.scheduler.ScheduleType
import io.airpilot.android.scheduler.ScheduledTask
import io.airpilot.android.scheduler.ScheduledTaskDatabase
import io.airpilot.android.scheduler.TaskScheduler

/**
 * Daily orders: hub jobs saved as scheduled tasks. They run on the app's own
 * alarm scheduler, need no model and no network, and post their result into
 * the chat thread. The prompt carries a "hub:<job>" marker so the alarm
 * receiver runs it locally instead of starting an AI session.
 */
object DailyOrders {
    const val PREFIX = "hub:"

    data class Job(val id: String, val label: String)

    val JOBS = listOf(
        Job("digest", "ملخص الإشعارات"),
        Job("mail", "ملفات الإيميل"),
        Job("photos", "خطة الصور"),
        Job("apps", "التطبيقات"),
        Job("day", "ابدأ يومي"),
    )

    fun labelOf(jobId: String): String = JOBS.firstOrNull { it.id == jobId }?.label ?: jobId

    fun promptFor(jobId: String): String = PREFIX + jobId

    /** Returns the job id when this scheduled task is a hub job. */
    fun jobOf(prompt: String): String? {
        val trimmed = prompt.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        val id = trimmed.removePrefix(PREFIX).trim().lowercase()
        return if (JOBS.any { it.id == id }) id else null
    }

    fun hubTasks(context: Context): List<ScheduledTask> =
        ScheduledTaskDatabase(context).listAll().filter { jobOf(it.prompt) != null }

    fun add(
        context: Context,
        jobId: String,
        hour: Int,
        minute: Int,
        weekly: Boolean,
        daysMask: Int = ScheduledTask.ALL_DAYS_MASK,
    ): ScheduledTask {
        val task = ScheduledTask(
            title = labelOf(jobId),
            prompt = promptFor(jobId),
            scheduleType = if (weekly) ScheduleType.WEEKLY else ScheduleType.DAILY,
            hourOfDay = hour.coerceIn(0, 23),
            minuteOfHour = minute.coerceIn(0, 59),
            daysMask = if (weekly) daysMask else ScheduledTask.ALL_DAYS_MASK,
            lockPolicy = LockPolicy.RUN_ON_UNLOCK,
        )
        ScheduledTaskDatabase(context).upsert(task)
        TaskScheduler.scheduleTask(context, task)
        return task
    }

    fun remove(context: Context, taskId: String) {
        TaskScheduler.cancelTask(context, taskId)
        ScheduledTaskDatabase(context).delete(taskId)
    }

    fun timeLabel(task: ScheduledTask): String {
        val hh = task.hourOfDay.toString().padStart(2, '0')
        val mm = task.minuteOfHour.toString().padStart(2, '0')
        val repeat = if (task.scheduleType == ScheduleType.WEEKLY) "أسبوعي" else "كل يوم"
        return "$hh:$mm · $repeat"
    }

    /** Runs one job locally and records it in the chat; used by the alarm receiver. */
    fun runNow(context: Context, jobId: String): String {
        val result = ChatBrain(context).runLocalJob(jobId)
            ?: return "أمر غير معروف: $jobId"
        runCatching { ChatStore(context).append(ChatStore.ROLE_APP, result, ChatStore.KIND_JOB) }
        return result
    }
}
