package com.kirayabook.app.notify

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.kirayabook.app.MainActivity
import com.kirayabook.app.R
import com.kirayabook.app.container
import com.kirayabook.app.data.World
import com.kirayabook.app.data.today
import com.kirayabook.app.localized
import com.kirayabook.app.ui.fmtMonth
import com.kirayabook.rules.Money
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.YearMonth

/** Home screen widget (version 1.1): this month's money received and still due. */
class KirayaWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        context.container.scope.launch {
            try { Widget.render(context) } finally { pending.finish() }
        }
    }
}

object Widget {
    /** Redraws every placed widget; does nothing when none is on the home screen. */
    fun update(ctx: Context) {
        ctx.container.scope.launch { runCatching { render(ctx) } }
    }

    data class Lines(val title: String, val received: String, val due: String)

    fun lines(ctx: Context, world: World, propertyId: String?, hindi: Boolean): Lines {
        val ym = YearMonth.from(today())
        val p = world.currentProperty(propertyId ?: "")
        val m = world.monthSummary(p?.id, ym)
        val owing = world.live.count { (p == null || it.property.id == p.id) && it.due > 0 }
        val title = listOfNotNull(p?.name, fmtMonth(ym, hindi)).joinToString(" · ")
        val received = ctx.getString(R.string.widget_received, Money.format(m.received))
        val due = when {
            world.live.isEmpty() -> ctx.getString(R.string.widget_empty)
            m.due > 0 || owing > 0 -> ctx.resources.getQuantityString(R.plurals.widget_due, owing.coerceAtLeast(1), Money.format(maxOf(m.due, 0)), owing)
            else -> ctx.getString(R.string.widget_all_paid)
        }
        return Lines(title, received, due)
    }

    suspend fun render(ctx: Context) {
        val manager = AppWidgetManager.getInstance(ctx) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(ctx, KirayaWidget::class.java))
        if (ids.isEmpty()) return
        val c = ctx.container
        val s = c.settingsStore.get()
        val world = c.world.value ?: c.repo.snapshot.first()
        val l = ctx.localized(s.lang)
        val lines = lines(l, world, s.currentPropertyId, s.isHindi)
        val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, 7, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val views = RemoteViews(ctx.packageName, R.layout.widget_kiraya).apply {
            setTextViewText(R.id.widget_title, lines.title)
            setTextViewText(R.id.widget_received, lines.received)
            setTextViewText(R.id.widget_due, lines.due)
            setOnClickPendingIntent(R.id.widget_root, pi)
        }
        manager.updateAppWidget(ids, views)
    }
}
