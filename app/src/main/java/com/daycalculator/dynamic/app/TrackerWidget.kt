package com.daycalculator.dynamic.app

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal data class WidgetTracker(val id: Long, val name: String, val summary: String, val details: String, val payload: String)

internal object TrackerWidgetData {
    private const val STORE = "daycalcy_tracker_widget_instances"
    fun trackers(context: Context): List<WidgetTracker> = runCatching {
        val raw = context.getSharedPreferences("daycalcy_saved_trackers", Context.MODE_PRIVATE).getString("items", "[]") ?: "[]"
        val array = JSONArray(raw)
        buildList { for (i in 0 until array.length()) { val o = array.optJSONObject(i) ?: continue; add(WidgetTracker(o.optLong("id"), o.optString("name"), o.optString("summary"), o.optString("details"), o.optString("payload"))) } }
    }.getOrDefault(emptyList())
    fun selected(context: Context, widgetId: Int): Long = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getLong("tracker_$widgetId", -1L)
    fun select(context: Context, widgetId: Int, trackerId: Long) { context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().putLong("tracker_$widgetId", trackerId).apply() }
    fun clear(context: Context, widgetId: Int) { context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().remove("tracker_$widgetId").apply() }
}

/** Shared provider logic for the two existing DayCalcy widget footprints. */
open class TrackerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { ids.forEach { update(context, manager, it) } }
    override fun onDeleted(context: Context, appWidgetIds: IntArray) { appWidgetIds.forEach { TrackerWidgetData.clear(context, it) }; super.onDeleted(context, appWidgetIds) }
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH_TRACKER) {
            val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            val manager = AppWidgetManager.getInstance(context)
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) updateForExistingWidget(context, manager, widgetId) else updateAll(context)
            return
        }
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_DATE_CHANGED || intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) updateAll(context)
    }
    companion object {
        private const val ACTION_REFRESH_TRACKER = "com.daycalculator.dynamic.app.TRACKER_WIDGET_REFRESH"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            listOf(SmallDateReminderWidget::class.java, WideDateReminderWidget::class.java, ResizableDayCalcyWidget::class.java).forEach { c ->
                manager.getAppWidgetIds(ComponentName(context, c)).filter { DateReminderWidget.selectedContentType(context, it) == "TRACKER" }.forEach { updateForExistingWidget(context, manager, it) }
            }
        }
        fun update(context: Context, manager: AppWidgetManager, widgetId: Int) = updateForExistingWidget(context, manager, widgetId)

        fun updateForExistingWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val width = DateReminderWidget.widgetWidth(context, manager, widgetId)
            val row = DateReminderWidget.isRowHeight(manager, widgetId)
            val large = width != WidgetWidth.COMPACT && !row
            val layout = when {
                row -> R.layout.widget_tracker_row
                large -> R.layout.widget_tracker_large
                else -> R.layout.widget_tracker_small
            }
            val views = RemoteViews(context.packageName, layout)
            val dark = isDark(context)
            val fg = if (dark) AndroidColor.WHITE else AndroidColor.rgb(17,17,17)
            val secondary = if (dark) AndroidColor.LTGRAY else AndroidColor.DKGRAY
            views.setInt(R.id.tracker_widget_root, "setBackgroundResource", if (dark) R.drawable.widget_background_dark else R.drawable.widget_background_light)
            views.setTextColor(R.id.tracker_widget_value, fg)
            views.setTextColor(R.id.tracker_widget_name, secondary)
            views.setTextColor(R.id.tracker_widget_subtitle, secondary)
            views.setTextColor(R.id.tracker_widget_extra, secondary)
            // Keep secondary tracker labels subdued while keeping key values readable.
            listOf(
                R.id.tracker_widget_target,
                R.id.tracker_widget_remaining,
                R.id.tracker_widget_time_progress_label,
                R.id.tracker_widget_dates
            ).forEach { views.setTextColor(it, secondary) }
            val selected = TrackerWidgetData.selected(context, widgetId)
            val tracker = TrackerWidgetData.trackers(context).firstOrNull { it.id == selected }
            if (tracker == null) {
                views.setTextViewText(R.id.tracker_widget_name, "Tap to configure")
                views.setTextViewText(R.id.tracker_widget_value, "Choose a tracker")
                views.setTextViewText(R.id.tracker_widget_extra, "")
                views.setViewVisibility(R.id.tracker_widget_value_progress_group, android.view.View.GONE)
                views.setViewVisibility(R.id.tracker_widget_time_progress_group, android.view.View.GONE)
                views.setViewVisibility(R.id.tracker_widget_ring, android.view.View.GONE)
                // The empty right-hand column would still take half the width and cut "Choose a tracker".
                views.setViewVisibility(R.id.tracker_widget_right_column, android.view.View.GONE)
            } else {
                views.setViewVisibility(R.id.tracker_widget_right_column, android.view.View.VISIBLE)
                val snapshot = calculateTrackerSnapshot(tracker.payload)
                val currentText = snapshot.formattedValue()
                views.setTextViewText(R.id.tracker_widget_name, tracker.name)
                views.setTextViewText(R.id.tracker_widget_value, currentText)
                views.setViewVisibility(R.id.tracker_widget_subtitle, android.view.View.GONE)

                val valueProgress = snapshot.valueProgress
                val valueGroupVisibility = if (valueProgress != null) android.view.View.VISIBLE else android.view.View.GONE
                views.setViewVisibility(R.id.tracker_widget_value_progress_group, valueGroupVisibility)
                if (valueProgress != null) {
                    val percent = (valueProgress * 100).roundToInt()
                    views.setProgressBar(R.id.tracker_widget_value_progress, 100, percent, false)
                    val targetText = formatTrackerNumber(snapshot.targetValue!!) +
                        if (large && snapshot.unit.isNotBlank()) " ${snapshot.unit}" else ""
                    views.setTextViewText(
                        R.id.tracker_widget_target,
                        if (snapshot.valueTargetReached) "Target reached" else "$percent% of $targetText"
                    )
                }

                // Small widget: one bar only (time bar when there is no value target).
                // Large widget: value bar plus a thinner time bar when a date range exists.
                val timeProgress = snapshot.timeProgress
                val showTime = timeProgress != null && (large || valueProgress == null)
                views.setViewVisibility(R.id.tracker_widget_time_progress_group, if (showTime) android.view.View.VISIBLE else android.view.View.GONE)
                if (showTime) {
                    val percent = (timeProgress!! * 100).roundToInt()
                    views.setProgressBar(R.id.tracker_widget_time_progress, 100, percent, false)
                    val endText = snapshot.targetDate?.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.getDefault()))
                    val label = when {
                        snapshot.dateTargetReached -> "Target date reached"
                        large && endText != null -> "$percent% of time · $endText"
                        else -> "$percent% of time"
                    }
                    views.setTextViewText(R.id.tracker_widget_time_progress_label, label)
                }
                views.setViewVisibility(R.id.tracker_widget_ring, android.view.View.GONE)
                views.setTextViewText(R.id.tracker_widget_extra, "")
            }
            // The smallest strip (2 cells wide) is too narrow for a progress bar: hide it so the
            // name and value get the full width. Set explicitly so a resize never leaves it stale.
            if (row && width == WidgetWidth.COMPACT) {
                views.setViewVisibility(R.id.tracker_widget_value_progress_group, android.view.View.GONE)
                views.setViewVisibility(R.id.tracker_widget_time_progress_group, android.view.View.GONE)
            }
            val rootIntent = if (tracker == null) {
                Intent(context, MainActivity::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    putExtra("daycalcy_configure_tracker_widget", true)
                }
            } else {
                Intent(context, MainActivity::class.java).apply {
                    action = "com.daycalculator.dynamic.app.OPEN_TRACKERS_FROM_WIDGET"
                    putExtra(MainActivity.EXTRA_OPEN_TRACKERS, true)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            }
            rootIntent.data = android.net.Uri.parse("daycalcy-tracker-root://widget/$widgetId/${if (tracker == null) "configure" else "open"}")
            val pi = PendingIntent.getActivity(context, widgetId + 9000, rootIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.tracker_widget_root, pi)

            manager.updateAppWidget(widgetId, views)
        }
        private fun isDark(context: Context): Boolean = when (context.getSharedPreferences("day_calculator_settings", Context.MODE_PRIVATE).getString("theme_mode", "SYSTEM")) {
            "LIGHT" -> false
            "DARK", "AMOLED" -> true
            else -> (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        private fun ringBitmap(context: Context, progress: Float, dark: Boolean): Bitmap {
            val size = (48 * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val canvas = Canvas(bitmap)
            val stroke = 4.5f * context.resources.displayMetrics.density
            val inset = stroke
            val rect = RectF(inset, inset, size - inset, size - inset)
            val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) 0xFF555555.toInt() else 0xFFD0D0D0.toInt(); style = Paint.Style.STROKE; strokeWidth = stroke }
            val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF69D38A.toInt(); style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
            canvas.drawArc(rect, 0f, 360f, false, track); if (progress > 0f) canvas.drawArc(rect, -90f, 360f * progress.coerceIn(0f,1f), false, arc)
            return bitmap
        }
    }
}
class TrackerWidgetSmall : TrackerWidgetProvider()
class TrackerWidgetLarge : TrackerWidgetProvider()

