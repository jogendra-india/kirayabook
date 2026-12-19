package com.kirayabook.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kirayabook.app.MainActivity
import com.kirayabook.app.R
import com.kirayabook.app.container
import com.kirayabook.app.data.IST
import com.kirayabook.app.data.World
import com.kirayabook.app.localized
import com.kirayabook.rules.Money
import com.kirayabook.rules.RowStatus
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Daily jobs (spec F2): charges at about 00:15, and one morning summary at the owner's time,
 * only when something is due, never before 8:00 or after 21:00, at most once a day (AC-22).
 */
object Daily {
    const val CHANNEL = "summary"
    const val EXTRA_OPEN = "open"
    const val OPEN_REMINDERS = "reminders"
    private const val NOTIF_ID = 42
    private const val PREFS = "daily"

    fun createChannel(ctx: Context, lang: String) {
        if (Build.VERSION.SDK_INT < 26) return
        val l = ctx.localized(lang)
        val ch = NotificationChannel(CHANNEL, l.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT)
        ch.description = l.getString(R.string.notif_channel_desc)
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun delayUntil(minutes: Int, now: ZonedDateTime = ZonedDateTime.now(IST)): Duration {
        var next = now.with(LocalTime.of(minutes / 60, minutes % 60))
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    fun schedule(ctx: Context, notifyMinutes: Int, replace: Boolean = false) {
        val wm = WorkManager.getInstance(ctx)
        val charges = PeriodicWorkRequestBuilder<ChargesWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delayUntil(15).toMinutes(), TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork("charges", ExistingPeriodicWorkPolicy.KEEP, charges)
        val summary = PeriodicWorkRequestBuilder<SummaryWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delayUntil(notifyMinutes).toMinutes(), TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(
            "summary",
            if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
            summary,
        )
    }

    /** Who to tell about: live tenants due today, overdue, or due within 3 days. */
    fun dueToday(w: World, day: LocalDate): Pair<Int, Long> {
        val list = w.live.filter { t ->
            val s = t.rowStatus(day)
            (s == RowStatus.OVERDUE || s == RowStatus.DUE_SOON) && t.due > 0
        }
        return list.size to list.sumOf { it.due }
    }

    /** Posts the summary if the quiet rules allow. Returns true when a notification was posted. */
    suspend fun maybeNotify(ctx: Context, now: ZonedDateTime = ZonedDateTime.now(IST)): Boolean {
        val c = ctx.container
        val s = c.settingsStore.get()
        if (!s.notifyOn) return false
        if (now.hour < 8 || now.hour >= 21) return false
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val day = now.toLocalDate()
        if (prefs.getString("last", null) == day.toString()) return false
        c.repo.refresh(day)
        val world = c.repo.snapshot.first()
        val (count, total) = dueToday(world, day)
        if (count == 0) return false
        val raise = if (s.increaseOn) world.increaseDue(null, day, s.increaseMonths, s.increaseSnoozed).size else 0
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return false
        val l = ctx.localized(s.lang)
        createChannel(ctx, s.lang)
        val open = Intent(ctx, MainActivity::class.java)
            .putExtra(EXTRA_OPEN, OPEN_REMINDERS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, 1, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = l.resources.getQuantityString(R.plurals.notif_due, count, count, Money.format(total)) +
            if (raise > 0) "\n" + l.resources.getQuantityString(R.plurals.notif_increase, raise, raise) else ""
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(l.getString(R.string.notif_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setColor(0xFF0F766E.toInt())
            .build()
        return try {
            nm.notify(NOTIF_ID, n)
            prefs.edit().putString("last", day.toString()).apply()
            true
        } catch (e: SecurityException) {
            false
        }
    }
}

class ChargesWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        applicationContext.container.repo.refresh()
        Widget.update(applicationContext)
        return Result.success()
    }
}

class SummaryWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Daily.maybeNotify(applicationContext)
        return Result.success()
    }
}

/** Re-arms the jobs after a reboot, an app update or a clock change. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Daily.schedule(context.applicationContext, 9 * 60)
    }
}
