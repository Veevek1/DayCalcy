package com.daycalculator.dynamic.app

import android.content.Context
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ContextThemeWrapper
import android.content.res.Configuration
import android.Manifest
import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.ColorFilter

class MainActivity : ComponentActivity() {
    /** Goes up every time the app comes back to the screen (for example from system settings). */
    var resumeTick by mutableIntStateOf(0)
        private set
    private var openReminderRequest by mutableStateOf(false)
    private var openTrackersRequest by mutableStateOf(false)
    private var openTodosRequest by mutableStateOf(false)
    private var openNewReminderRequest by mutableStateOf(false)
    private var focusNewTodoRequest by mutableStateOf(false)
    private var widgetConfigId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var configuringTrackerWidget: Boolean = false
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureSystemBars()
        applySystemBarAppearance(loadThemeMode(this))

        widgetConfigId = widgetConfigIdFrom(intent)
        if (widgetConfigId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            // The launcher has asked MainActivity to configure one specific widget.
            // Start canceled so backing out tells the launcher not to keep the unconfigured widget.
            setResult(RESULT_CANCELED, Intent().putExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID, widgetConfigId
            ))
            configuringTrackerWidget = isTrackerWidget(widgetConfigId, intent)
            setContent {
                WidgetReminderChooser(
                    appWidgetId = widgetConfigId,
                    isTrackerWidget = configuringTrackerWidget,
                    onDone = { finish() },
                    onCancel = { finish() }
                )
            }
            return
        }

        ReminderScheduler.createChannel(this)
        ReminderScheduler.rescheduleAll(this)
        ReminderScheduler.scheduleYearProgressNotifications(this)
        DateReminderWidget.updateAll(this)
        TrackerWidgetProvider.updateAll(this)
        openReminderRequest = intent.getBooleanExtra(EXTRA_OPEN_REMINDER, false) ||
            intent.getBooleanExtra(EXTRA_OPEN_YEAR_PROGRESS, false)
        // The launcher shortcuts only act on a fresh start. After a rotation, a theme change or the
        // restore screen's reload the same intent comes back and must not jump to the screen again.
        val freshStart = savedInstanceState == null
        openNewReminderRequest = freshStart && intent.action == ACTION_NEW_REMINDER
        openTrackersRequest = intent.getBooleanExtra(EXTRA_OPEN_TRACKERS, false)
        openTodosRequest = intent.getBooleanExtra(EXTRA_OPEN_TODOS, false) ||
            (freshStart && intent.action == ACTION_NEW_TODO)
        focusNewTodoRequest = freshStart && intent.action == ACTION_NEW_TODO
        setContent {
            DayCalculatorApp(
                openReminder = openReminderRequest,
                onOpenReminderHandled = { openReminderRequest = false },
                openTrackers = openTrackersRequest,
                onOpenTrackersHandled = { openTrackersRequest = false },
                openTodos = openTodosRequest,
                onOpenTodosHandled = { openTodosRequest = false },
                focusNewTodo = focusNewTodoRequest,
                onFocusNewTodoHandled = { focusNewTodoRequest = false },
                openNewReminder = openNewReminderRequest,
                onOpenNewReminderHandled = { openNewReminderRequest = false }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newWidgetId = widgetConfigIdFrom(intent)
        if (newWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            widgetConfigId = newWidgetId
            setResult(RESULT_CANCELED, Intent().putExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID, widgetConfigId
            ))
            configuringTrackerWidget = isTrackerWidget(widgetConfigId, intent)
            setContent {
                WidgetReminderChooser(
                    appWidgetId = widgetConfigId,
                    isTrackerWidget = configuringTrackerWidget,
                    onDone = { finish() },
                    onCancel = { finish() }
                )
            }
            return
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_REMINDER, false) ||
            intent.getBooleanExtra(EXTRA_OPEN_YEAR_PROGRESS, false)
        ) {
            openReminderRequest = true
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_TRACKERS, false)) {
            openTrackersRequest = true
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_TODOS, false)) {
            openTodosRequest = true
        }
        if (intent.action == ACTION_NEW_REMINDER) {
            openNewReminderRequest = true
        }
        if (intent.action == ACTION_NEW_TODO) {
            openTodosRequest = true
            focusNewTodoRequest = true
        }
    }

    companion object {
        const val EXTRA_OPEN_TRACKERS = "daycalcy_open_trackers"
        const val EXTRA_OPEN_TODOS = "daycalcy_open_todos"
        /** Used by the "New reminder" launcher shortcut. */
        const val ACTION_NEW_REMINDER = "com.daycalculator.dynamic.app.NEW_REMINDER"
        /** Used by the "New to-do" launcher shortcut. */
        const val ACTION_NEW_TODO = "com.daycalculator.dynamic.app.NEW_TODO"
    }

    private fun isTrackerWidget(widgetId: Int, intent: Intent?): Boolean {
        if (intent?.getBooleanExtra("daycalcy_configure_tracker_widget", false) == true) return true
        val info = runCatching { AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId) }.getOrNull()
        return info?.provider?.className == TrackerWidgetSmall::class.java.name ||
            info?.provider?.className == TrackerWidgetLarge::class.java.name
    }

    private fun widgetConfigIdFrom(intent: Intent?): Int {
        if (intent?.action != AppWidgetManager.ACTION_APPWIDGET_CONFIGURE) {
            return AppWidgetManager.INVALID_APPWIDGET_ID
        }
        return intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
    }

    private fun configureSystemBars() {
        // Configure transparent edge-to-edge system bars once when the Activity
        // starts. Do not re-run the edge-to-edge API during a theme switch;
        // changing the window bar colors/styles at that moment can produce a
        // one-frame flash in the status-bar area.
        WindowCompat.setDecorFitsSystemWindows(window, false)

        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
            window.navigationBarDividerColor = android.graphics.Color.TRANSPARENT
        }
    }

    fun applySystemBarAppearance(themeMode: ThemeMode) {
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val effectiveMode = resolveEffectiveThemeMode(this, themeMode, systemDark)
        val dark = effectiveMode != ThemeMode.LIGHT

        // Only change the icon appearance here. The bars themselves remain
        // transparent, so the app's Compose background is visible underneath
        // both the status bar and navigation bar without a color transition.
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    fun requestNotificationPermissionIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
        ReminderScheduler.rescheduleAll(this)
    }

    fun requestExactAlarmPermissionIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val alarm = getSystemService(android.content.Context.ALARM_SERVICE) as android.app.AlarmManager
            val prefs = getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
            // Only the first time. After that the note in the reminder form lets the user decide.
            if (!alarm.canScheduleExactAlarms() && !prefs.getBoolean("exact_alarm_prompted", false)) {
                prefs.edit().putBoolean("exact_alarm_prompted", true).apply()
                runCatching {
                    startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = android.net.Uri.parse("package:$packageName")
                    })
                }
            }
        }
    }
}

private const val EXTRA_OPEN_REMINDER = "open_reminder"
private const val EXTRA_OPEN_YEAR_PROGRESS = "open_year_progress"

private const val PREFS_NAME = "day_calculator_settings"
private const val THEME_KEY = "theme_mode"
private const val HOLIDAYS_KEY = "custom_holidays"

/** Historical calculations are previews; they must not overwrite the user's separately saved calculator inputs. */
private val LocalCalculatorStatePersistenceEnabled = compositionLocalOf { true }

enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

enum class MainTab(val label: String) {
    AGE("Age"), DIFFERENCE("Date Difference"), ADD_SUBTRACT("Add / Subtract"), COUNTER("Day Counter"), WEEKDAY("Day of Week"), VALUE_TRACKER("Value Tracker"), REMINDER("Date Reminder"), DURATION("Duration Calculator"), CALENDAR("Calendar"), HISTORY("History"), TRACKERS("Saved Trackers"), TODOS("To-do List"), CHANGELOG("Changelog")
}

data class DateParts(val day: Int?, val month: Int?, val year: Int?)
data class Holiday(val month: Int, val day: Int, val name: String)


enum class HistoryType(val label: String) {
    AGE("Age"), DIFFERENCE("Date Difference"), ADD_SUBTRACT("Add / Subtract"), COUNTER("Day Counter"), WEEKDAY("Day of Week"), DURATION("Duration Calculator"), VALUE_TRACKER("Value Tracker")
}

data class HistoryEntry(
    val id: Long,
    val type: HistoryType,
    val timestamp: Long,
    val summary: String,
    val details: String,
    val payload: String
)

private const val HISTORY_PREFS = "day_calculator_history"
private const val HISTORY_KEY = "entries"
private const val MAX_HISTORY_ENTRIES = 100

private object HistoryStore {
    fun load(context: Context): List<HistoryEntry> {
        val raw = context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
            .getString(HISTORY_KEY, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val type = runCatching { HistoryType.valueOf(o.optString("type")) }.getOrNull() ?: continue
                    add(HistoryEntry(o.optLong("id"), type, o.optLong("timestamp"), o.optString("summary"), o.optString("details"), o.optString("payload")))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun nextId(context: Context): Long {
        val maxExisting = load(context).maxOfOrNull { it.id } ?: 0L
        return maxOf(System.currentTimeMillis(), maxExisting + 1L)
    }

    fun add(context: Context, entry: HistoryEntry) {
        save(context, (listOf(entry) + load(context)).distinctBy { it.id }.take(MAX_HISTORY_ENTRIES))
    }

    fun addCalculationUnlessAlreadyLatest(context: Context, entry: HistoryEntry) {
        // Calculator state survives leaving/reopening a tool and app restarts. Remember
        // the last logged payload per calculator so restoring a completed result does
        // not create a duplicate history entry. A different result replaces this marker.
        val prefs = context.getSharedPreferences("daycalcy_history_log_guard", Context.MODE_PRIVATE)
        val key = entry.type.name
        if (prefs.getString(key, null) == entry.payload) return
        add(context, entry)
        prefs.edit().putString(key, entry.payload).apply()
    }

    fun delete(context: Context, id: Long) {
        val entries = load(context)
        val removed = entries.firstOrNull { it.id == id }
        save(context, entries.filterNot { it.id == id })
        if (removed != null) {
            val guards = context.getSharedPreferences("daycalcy_history_log_guard", Context.MODE_PRIVATE)
            if (guards.getString(removed.type.name, null) == removed.payload) {
                guards.edit().remove(removed.type.name).apply()
            }
        }
    }

    fun clear(context: Context) {
        save(context, emptyList())
        // Clearing History must also clear the duplicate-prevention markers;
        // otherwise recalculating the same result would incorrectly be skipped.
        context.getSharedPreferences("daycalcy_history_log_guard", Context.MODE_PRIVATE)
            .edit().clear().apply()
    }

    private fun save(context: Context, entries: List<HistoryEntry>) {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(JSONObject().apply {
                put("id", e.id); put("type", e.type.name); put("timestamp", e.timestamp)
                put("summary", e.summary); put("details", e.details); put("payload", e.payload)
            })
        }
        context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE).edit().putString(HISTORY_KEY, array.toString()).apply()
    }
}

data class SavedTracker(
    val id: Long,
    val name: String,
    val summary: String,
    val details: String,
    val payload: String,
    val createdAt: Long
)

private object TrackerStore {
    private const val PREFS = "daycalcy_saved_trackers"
    private const val KEY = "items"

    fun load(context: Context): List<SavedTracker> = runCatching {
        val array = JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]")
        buildList { for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            add(SavedTracker(o.optLong("id"), o.optString("name"), o.optString("summary"), o.optString("details"), o.optString("payload"), o.optLong("createdAt")))
        } }
    }.getOrDefault(emptyList())

    fun save(context: Context, tracker: SavedTracker) {
        val items = listOf(tracker) + load(context).filterNot { it.id == tracker.id }
        val array = JSONArray()
        items.forEach { t -> array.put(JSONObject().put("id", t.id).put("name", t.name).put("summary", t.summary).put("details", t.details).put("payload", t.payload).put("createdAt", t.createdAt)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
        TrackerWidgetProvider.updateAll(context)
    }

    fun delete(context: Context, id: Long) {
        val array = JSONArray()
        load(context).filterNot { it.id == id }.forEach { t -> array.put(JSONObject().put("id", t.id).put("name", t.name).put("summary", t.summary).put("details", t.details).put("payload", t.payload).put("createdAt", t.createdAt)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
        TrackerWidgetProvider.updateAll(context)
    }
}

private fun datePayload(date: LocalDate): JSONObject = JSONObject().put("date", date.toString())
private fun parseDatePayload(payload: String, key: String): LocalDate? = runCatching { LocalDate.parse(JSONObject(payload).optString(key)) }.getOrNull()
private fun datesInHistoryEntry(entry: HistoryEntry): Set<LocalDate> = Regex("\\b\\d{4}-\\d{2}-\\d{2}\\b").findAll(entry.payload).mapNotNull { runCatching { LocalDate.parse(it.value) }.getOrNull() }.toSet()

// Savers so calculator input and navigation survive rotation / process death.
private const val SAVER_NONE = Int.MIN_VALUE

private val DateInputStateSaver = Saver<DateInputState, List<Int>>(
    save = { listOf(it.day ?: SAVER_NONE, it.month ?: SAVER_NONE, it.year ?: SAVER_NONE) },
    restore = {
        DateInputState(
            it[0].takeIf { v -> v != SAVER_NONE },
            it[1].takeIf { v -> v != SAVER_NONE },
            it[2].takeIf { v -> v != SAVER_NONE }
        )
    }
)

private val LocalDateSaver = Saver<LocalDate, String>(
    save = { it.toString() },
    restore = { LocalDate.parse(it) }
)

private val NullableLocalDateSaver = Saver<LocalDate?, String>(
    save = { it?.toString() ?: "" },
    restore = { if (it.isEmpty()) null else LocalDate.parse(it) }
)

private val LocalTimeSaver = Saver<LocalTime, Int>(
    save = { it.toSecondOfDay() },
    restore = { LocalTime.ofSecondOfDay(it.toLong()) }
)

private val HistoryEntrySaver = Saver<HistoryEntry?, List<Any>>(
    save = { e ->
        if (e == null) emptyList()
        else listOf(e.id, e.type.name, e.timestamp, e.summary, e.details, e.payload)
    },
    restore = { l ->
        if (l.isEmpty()) null
        else HistoryEntry(
            id = l[0] as Long,
            type = HistoryType.valueOf(l[1] as String),
            timestamp = l[2] as Long,
            summary = l[3] as String,
            details = l[4] as String,
            payload = l[5] as String
        )
    }
)

data class DateInputState(
    val day: Int? = null,
    val month: Int? = null,
    val year: Int? = null
) {
    fun toDate(): LocalDate? = try {
        if (day == null || month == null || year == null) null
        else LocalDate.of(year, month, day)
    } catch (_: DateTimeException) { null }

    companion object {
        fun from(date: LocalDate) = DateInputState(date.dayOfMonth, date.monthValue, date.year)
    }
}

/** Persists calculator fields locally so leaving a tool or restarting the app restores its last state. */
@Composable
private fun <T> rememberPersistentState(
    key: String,
    initialValue: T,
    encode: (T) -> String,
    decode: (String) -> T
): MutableState<T> {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val preferences = remember { context.getSharedPreferences("daycalcy_calculator_state", Context.MODE_PRIVATE) }
    val state = remember(key) {
        val saved = preferences.getString(key, null)
        mutableStateOf(if (saved == null) initialValue else runCatching { decode(saved) }.getOrDefault(initialValue))
    }
    val persistenceEnabled = LocalCalculatorStatePersistenceEnabled.current
    SideEffect {
        if (persistenceEnabled) preferences.edit().putString(key, encode(state.value)).apply()
    }
    return state
}

private fun encodeDateInput(value: DateInputState): String = JSONObject()
    .put("day", value.day ?: JSONObject.NULL)
    .put("month", value.month ?: JSONObject.NULL)
    .put("year", value.year ?: JSONObject.NULL).toString()

private fun decodeDateInput(value: String): DateInputState {
    val json = JSONObject(value)
    return DateInputState(
        json.optInt("day").takeIf { !json.isNull("day") },
        json.optInt("month").takeIf { !json.isNull("month") },
        json.optInt("year").takeIf { !json.isNull("year") }
    )
}

private fun encodeTime(value: LocalTime): String = value.toString()
private fun decodeTime(value: String): LocalTime = LocalTime.parse(value)

private val monthNames = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December"
)

private const val THEME_MIGRATION_3439_KEY = "theme_mode_migrated_3439"

private fun loadThemeMode(context: Context): ThemeMode {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val stored = prefs.getString(THEME_KEY, ThemeMode.SYSTEM.name)
    // Before 3.43.9, DARK meant pure black. Preserve that existing choice as AMOLED
    // exactly once; subsequent DARK selections refer to the new charcoal theme.
    if (!prefs.getBoolean(THEME_MIGRATION_3439_KEY, false)) {
        val migratedLegacyPureDark = stored == "DARK"
        if (migratedLegacyPureDark) {
            prefs.edit()
                .putString(THEME_KEY, ThemeMode.AMOLED.name)
                .putString(LAST_DARK_THEME_KEY, ThemeMode.AMOLED.name)
                .apply()
        }
        prefs.edit().putBoolean(THEME_MIGRATION_3439_KEY, true).apply()
        if (migratedLegacyPureDark) { DateReminderWidget.updateAll(context); TrackerWidgetProvider.updateAll(context) }
        return if (migratedLegacyPureDark) ThemeMode.AMOLED else when (stored) {
            ThemeMode.LIGHT.name -> ThemeMode.LIGHT
            ThemeMode.AMOLED.name -> ThemeMode.AMOLED
            null -> ThemeMode.SYSTEM
            else -> ThemeMode.SYSTEM
        }
    }
    return when (stored) {
        ThemeMode.LIGHT.name -> ThemeMode.LIGHT
        ThemeMode.DARK.name -> ThemeMode.DARK
        ThemeMode.AMOLED.name -> ThemeMode.AMOLED
        else -> ThemeMode.SYSTEM
    }
}

private const val LAST_DARK_THEME_KEY = "last_manual_dark_theme"

private fun resolveEffectiveThemeMode(
    context: Context,
    selectedMode: ThemeMode,
    systemDark: Boolean
): ThemeMode {
    if (selectedMode != ThemeMode.SYSTEM) return selectedMode
    if (!systemDark) return ThemeMode.LIGHT

    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    // System Default on a dark phone: Dark, unless the user has picked AMOLED themselves.
    return if (prefs.getString(LAST_DARK_THEME_KEY, ThemeMode.DARK.name) == ThemeMode.AMOLED.name) ThemeMode.AMOLED else ThemeMode.DARK
}

private fun saveThemeMode(context: Context, mode: ThemeMode) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val editor = prefs.edit().putString(THEME_KEY, mode.name)
    if (mode == ThemeMode.DARK || mode == ThemeMode.AMOLED) {
        editor.putString(LAST_DARK_THEME_KEY, mode.name)
    }
    editor.apply()
    DateReminderWidget.updateAll(context)
    TrackerWidgetProvider.updateAll(context)
}

private fun loadHolidays(context: Context): List<Holiday> {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(HOLIDAYS_KEY, "") ?: ""
    return raw.split("\n").mapNotNull { line ->
        val p = line.split("|", limit = 2)
        if (p.size != 2) return@mapNotNull null
        val md = p[0].split("-", limit = 2)
        if (md.size != 2) return@mapNotNull null
        val m = md[0].toIntOrNull() ?: return@mapNotNull null
        val d = md[1].toIntOrNull() ?: return@mapNotNull null
        if (m !in 1..12 || d !in 1..31 || p[1].isBlank()) null else Holiday(m, d, p[1])
    }
}

private fun saveHolidays(context: Context, holidays: List<Holiday>) {
    val raw = holidays.joinToString("\n") { "%02d-%02d|%s".format(it.month, it.day, it.name.replace("|", " ")) }
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(HOLIDAYS_KEY, raw).apply()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetReminderChooser(
    appWidgetId: Int,
    isTrackerWidget: Boolean = false,
    onDone: () -> Unit,
    onCancel: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val themeMode = remember { mutableStateOf(loadThemeMode(context)) }
    val effectiveThemeMode = resolveEffectiveThemeMode(context, themeMode.value, isSystemInDarkTheme())
    val dark = effectiveThemeMode != ThemeMode.LIGHT
    val storedType = remember {
        if (isTrackerWidget) "TRACKER" else DateReminderWidget.selectedContentType(context, appWidgetId)
    }
    var selectedType by remember { mutableStateOf(storedType) }
    var selectedId by remember {
        mutableStateOf(
            when (storedType) {
                "TRACKER" -> TrackerWidgetData.selected(context, appWidgetId).takeIf { it >= 0L }?.toString()
                else -> DateReminderWidget.selectedReminderId(context, appWidgetId)
            }
        )
    }
    val reminders = remember { ReminderStore.load(context) }
    val trackers = remember { TrackerStore.load(context) }
    val yearProgressEnabled = remember { mutableStateOf(DateReminderWidget.isYearProgressEnabled(context)) }

    MaterialTheme(
        colorScheme = if (dark) darkColorScheme(
            primary = Color.White,
            onPrimary = Color.Black,
            background = if (effectiveThemeMode == ThemeMode.AMOLED) Color.Black else Color(0xFF121212),
            surface = if (effectiveThemeMode == ThemeMode.AMOLED) Color.Black else Color(0xFF181818),
            surfaceVariant = if (effectiveThemeMode == ThemeMode.AMOLED) Color(0xFF151515) else Color(0xFF242424),
            surfaceContainerLowest = if (effectiveThemeMode == ThemeMode.AMOLED) Color.Black else Color(0xFF101010),
            surfaceContainerLow = if (effectiveThemeMode == ThemeMode.AMOLED) Color(0xFF080808) else Color(0xFF191919),
            surfaceContainer = if (effectiveThemeMode == ThemeMode.AMOLED) Color(0xFF101010) else Color(0xFF202020),
            surfaceContainerHigh = if (effectiveThemeMode == ThemeMode.AMOLED) Color(0xFF151515) else Color(0xFF292929),
            surfaceContainerHighest = if (effectiveThemeMode == ThemeMode.AMOLED) Color(0xFF1C1C1C) else Color(0xFF303030),
            onBackground = Color(0xFFF5F5F5),
            onSurface = Color(0xFFF5F5F5),
            onSurfaceVariant = Color(0xFFBDBDBD),
            outline = if (effectiveThemeMode == ThemeMode.AMOLED) Color(0xFF444444) else Color(0xFF505050),
            outlineVariant = if (effectiveThemeMode == ThemeMode.AMOLED) Color(0xFF444444) else Color(0xFF505050),
            secondaryContainer = if (effectiveThemeMode == ThemeMode.AMOLED) Color(0xFF2A2A2A) else Color(0xFF383838),
            onSecondaryContainer = Color(0xFFF5F5F5)
        ) else lightColorScheme(
            primary = Color(0xFF111111),
            onPrimary = Color.White,
            background = Color.White,
            surface = Color.White,
            surfaceVariant = Color(0xFFF5F5F5),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFFAFAFA),
            surfaceContainer = Color(0xFFF7F7F7),
            surfaceContainerHigh = Color(0xFFF3F3F3),
            surfaceContainerHighest = Color(0xFFEFEFEF),
            onBackground = Color(0xFF1C1B1F),
            onSurface = Color(0xFF1C1B1F),
            onSurfaceVariant = Color(0xFF49454F),
            outline = Color(0xFF777777),
            outlineVariant = Color(0xFFD0D0D0),
            secondaryContainer = Color(0xFFE5E5E5),
            onSecondaryContainer = Color(0xFF1C1B1F)
        )
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text(if (selectedType == "TRACKER") "Choose tracker" else "Choose reminder") },
                    navigationIcon = {
                        IconButton(onClick = onCancel) { GlyphIcon(GlyphKind.CLOSE, stroke = 1.4.dp) }
                    },
                    actions = {
                        TextButton(
                            enabled = selectedId != null,
                            onClick = {
                                val id = selectedId ?: return@TextButton
                                DateReminderWidget.setSelectedContentType(context, appWidgetId, selectedType)
                                when {
                                    selectedType == "TRACKER" -> TrackerWidgetData.select(context, appWidgetId, id.toLong())
                                    else -> DateReminderWidget.setSelectedReminder(context, appWidgetId, id)
                                }
                                DateReminderWidget.updateAppWidget(context, AppWidgetManager.getInstance(context), appWidgetId)
                                val result = Intent().putExtra(
                                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                                    appWidgetId
                                )
                                (context as? ComponentActivity)?.setResult(Activity.RESULT_OK, result)
                                onDone()
                            }
                        ) { Text("✓") }
                    }
                )
            }
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("REMINDER" to "Reminder", "TRACKER" to "Tracker").forEach { (type, label) ->
                        Surface(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable {
                                selectedType = type
                                selectedId = when (type) {
                                    "TRACKER" -> TrackerWidgetData.selected(context, appWidgetId).takeIf { it >= 0L }?.toString()
                                    else -> DateReminderWidget.selectedReminderId(context, appWidgetId)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selectedType == type) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(label, modifier = Modifier.padding(vertical = 12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    when (selectedType) {
                        "TRACKER" -> "Select which saved tracker this widget should display."
                        else -> "Select which reminder this widget should display."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                if (selectedType == "TRACKER" && trackers.isEmpty()) {
                    Text("No saved trackers yet. Open DayCalcy, save a Value Tracker, then add this widget.", style = MaterialTheme.typography.bodyLarge)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (selectedType == "TRACKER") {
                            items(trackers, key = { "tracker-${it.id}" }) { tracker ->
                                val checked = selectedId == tracker.id.toString()
                                Surface(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { selectedId = tracker.id.toString() }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(selected = checked, onClick = { selectedId = tracker.id.toString() })
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(tracker.name, style = MaterialTheme.typography.titleMedium)
                                            Text(tracker.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                        if (selectedType != "TRACKER" && yearProgressEnabled.value) {
                            item(key = DateReminderWidget.YEAR_PROGRESS_ID) {
                                val checked = selectedId == DateReminderWidget.YEAR_PROGRESS_ID
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedId = DateReminderWidget.YEAR_PROGRESS_ID },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = checked,
                                            onClick = { selectedId = DateReminderWidget.YEAR_PROGRESS_ID }
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text("Year Progress", style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                "${LocalDate.now().year} • Automatically tracks the current year",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (selectedType != "TRACKER") items(reminders, key = { it.id }) { reminder ->
                            val checked = reminder.id == selectedId
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedId = reminder.id },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = checked,
                                        onClick = { selectedId = reminder.id }
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            reminder.title,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            "${reminder.date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault()))} • ${reminder.time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayCalculatorApp(
    openReminder: Boolean = false,
    onOpenReminderHandled: () -> Unit = {},
    openTrackers: Boolean = false,
    onOpenTrackersHandled: () -> Unit = {},
    openTodos: Boolean = false,
    onOpenTodosHandled: () -> Unit = {},
    openNewReminder: Boolean = false,
    onOpenNewReminderHandled: () -> Unit = {},
    focusNewTodo: Boolean = false,
    onFocusNewTodoHandled: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var themeMode by remember { mutableStateOf(loadThemeMode(context)) }
    var selectedTool by rememberSaveable { mutableStateOf<MainTab?>(null) }
    var holidays by remember { mutableStateOf(loadHolidays(context)) }
    var showHolidaySettings by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showBackup by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    var startNewReminderForm by remember { mutableStateOf(false) }
    var startTodoFocus by remember { mutableStateOf(false) }
    var returnToAboutFromChangelog by rememberSaveable { mutableStateOf(false) }
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    var darkVariantRefresh by rememberSaveable { mutableStateOf(0) }
    var historyEntry by rememberSaveable(stateSaver = HistoryEntrySaver) { mutableStateOf<HistoryEntry?>(null) }
    var creatingTracker by rememberSaveable { mutableStateOf(false) }
    var returnTool by rememberSaveable { mutableStateOf<MainTab?>(null) }
    var calendarReminderId by rememberSaveable { mutableStateOf<String?>(null) }
    var calendarMonth by rememberSaveable(stateSaver = LocalDateSaver) { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var calendarSelectedDate by rememberSaveable(stateSaver = NullableLocalDateSaver) { mutableStateOf<LocalDate?>(LocalDate.now()) }

    val effectiveThemeMode = resolveEffectiveThemeMode(context, themeMode, isSystemInDarkTheme())
    val darkTheme = effectiveThemeMode != ThemeMode.LIGHT

    // Keep a separate scroll state for Home and every tool. A tool opened fresh
    // starts at the top; returning from a child screen restores its prior state.
    val homeScrollState = rememberScrollState()
    val toolScrollStates = rememberSaveable(
        saver = Saver<MutableMap<MainTab, ScrollState>, Map<String, Int>>(
            save = { states -> states.mapKeys { it.key.name }.mapValues { it.value.value } },
            restore = { saved ->
                mutableStateMapOf<MainTab, ScrollState>().apply {
                    MainTab.entries.forEach { tab -> put(tab, ScrollState(saved[tab.name] ?: 0)) }
                }
            }
        )
    ) {
        mutableStateMapOf<MainTab, ScrollState>().apply {
            MainTab.entries.forEach { put(it, ScrollState(0)) }
        }
    }
    // Snapshot the delegated state before using it in a lambda; this avoids Kotlin's
    // delegated-property smart-cast limitation while keeping per-tool scroll restoration.
    val activeToolForScroll = selectedTool
    val contentScrollState = activeToolForScroll?.let { tool -> toolScrollStates.getValue(tool) } ?: homeScrollState

    LaunchedEffect(openReminder) {
        if (openReminder) {
            toolScrollStates[MainTab.REMINDER] = ScrollState(0)
            selectedTool = MainTab.REMINDER
            onOpenReminderHandled()
        }
    }
    // After a backup restore the app reloads itself; say what was restored once it is back.
    LaunchedEffect(Unit) {
        DayCalcyBackup.takePendingNotice(context)?.let {
            snackbarHostState.showSnackbar(message = it, duration = SnackbarDuration.Long)
        }
    }
    LaunchedEffect(focusNewTodo) {
        if (focusNewTodo) {
            startTodoFocus = true
            onFocusNewTodoHandled()
        }
    }
    LaunchedEffect(openNewReminder) {
        if (openNewReminder) {
            toolScrollStates[MainTab.REMINDER] = ScrollState(0)
            selectedTool = MainTab.REMINDER
            startNewReminderForm = true
            onOpenNewReminderHandled()
        }
    }
    LaunchedEffect(openTrackers) {
        if (openTrackers) {
            toolScrollStates[MainTab.TRACKERS] = ScrollState(0)
            historyEntry = null
            returnTool = null
            selectedTool = MainTab.TRACKERS
            onOpenTrackersHandled()
        }
    }
    LaunchedEffect(openTodos) {
        if (openTodos) {
            toolScrollStates[MainTab.TODOS] = ScrollState(0)
            historyEntry = null
            returnTool = null
            selectedTool = MainTab.TODOS
            onOpenTodosHandled()
        }
    }

    fun navigateBack() {
        if (selectedTool == MainTab.CHANGELOG && returnToAboutFromChangelog) {
            selectedTool = null
            historyEntry = null
            returnToAboutFromChangelog = false
            showAbout = true
        } else if (returnTool != null) {
            selectedTool = returnTool
            returnTool = null
            historyEntry = null
        } else {
            selectedTool = null
            historyEntry = null
        }
    }

    BackHandler(enabled = selectedTool != null) { navigateBack() }

    MaterialTheme(
        colorScheme = if (darkTheme) darkColorScheme(
            primary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
            onPrimary = androidx.compose.ui.graphics.Color(0xFF000000),
            background = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF000000) else androidx.compose.ui.graphics.Color(0xFF121212),
            surface = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF000000) else androidx.compose.ui.graphics.Color(0xFF181818),
            surfaceVariant = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF151515) else androidx.compose.ui.graphics.Color(0xFF242424),
            surfaceContainerLowest = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF000000) else androidx.compose.ui.graphics.Color(0xFF101010),
            surfaceContainerLow = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF080808) else androidx.compose.ui.graphics.Color(0xFF191919),
            surfaceContainer = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF101010) else androidx.compose.ui.graphics.Color(0xFF202020),
            surfaceContainerHigh = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF151515) else androidx.compose.ui.graphics.Color(0xFF292929),
            surfaceContainerHighest = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF1C1C1C) else androidx.compose.ui.graphics.Color(0xFF303030),
            onBackground = androidx.compose.ui.graphics.Color(0xFFF5F5F5),
            onSurface = androidx.compose.ui.graphics.Color(0xFFF5F5F5),
            onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFBDBDBD),
            outline = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF444444) else androidx.compose.ui.graphics.Color(0xFF505050),
            outlineVariant = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF444444) else androidx.compose.ui.graphics.Color(0xFF505050),
            secondaryContainer = if (effectiveThemeMode == ThemeMode.AMOLED) androidx.compose.ui.graphics.Color(0xFF2A2A2A) else androidx.compose.ui.graphics.Color(0xFF383838),
            onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFFF5F5F5)
        ) else lightColorScheme(
            primary = androidx.compose.ui.graphics.Color(0xFF111111),
            onPrimary = androidx.compose.ui.graphics.Color.White,
            background = androidx.compose.ui.graphics.Color.White,
            surface = androidx.compose.ui.graphics.Color.White,
            surfaceVariant = androidx.compose.ui.graphics.Color(0xFFF5F5F5),
            surfaceContainerLowest = androidx.compose.ui.graphics.Color.White,
            surfaceContainerLow = androidx.compose.ui.graphics.Color(0xFFFAFAFA),
            surfaceContainer = androidx.compose.ui.graphics.Color(0xFFF7F7F7),
            surfaceContainerHigh = androidx.compose.ui.graphics.Color(0xFFF3F3F3),
            surfaceContainerHighest = androidx.compose.ui.graphics.Color(0xFFEFEFEF),
            onBackground = androidx.compose.ui.graphics.Color(0xFF1C1B1F),
            onSurface = androidx.compose.ui.graphics.Color(0xFF1C1B1F),
            onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF49454F),
            outline = androidx.compose.ui.graphics.Color(0xFF777777),
            outlineVariant = androidx.compose.ui.graphics.Color(0xFFD0D0D0),
            secondaryContainer = androidx.compose.ui.graphics.Color(0xFFE5E5E5),
            onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF1C1B1F)
        )
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.statusBars,
            snackbarHost = {
                SnackbarHost(snackbarHostState, modifier = Modifier.navigationBarsPadding()) { data ->
                    // Same grey surfaces, text colour and rounded corners as the app's dialogs and cards.
                    Snackbar(
                        snackbarData = data,
                        shape = RoundedCornerShape(14.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        actionColor = MaterialTheme.colorScheme.primary
                    )
                }
            },
            topBar = {
                // Keep the app bar background outside the Material3 top-app-bar color
                // animation. This prevents the brief gray/white flash seen during
                // Light <-> Dark <-> System theme changes.
                Surface(color = MaterialTheme.colorScheme.background) {
                    CenterAlignedTopAppBar(
                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = Color.Transparent,
                            scrolledContainerColor = Color.Transparent
                        ),
                    navigationIcon = {
                        if (selectedTool != null) {
                            IconButton(
                                onClick = { navigateBack() },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                GlyphIcon(GlyphKind.BACK, size = 24.dp, stroke = 1.6.dp)
                            }
                        } else {
                            // Home screen only: backup and restore, level with the three dots.
                            IconButton(
                                onClick = {
                                    menuExpanded = false
                                    showBackup = true
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = BackupIconVector,
                                    contentDescription = "Backup",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    },
                    title = {
                        Text(
                            selectedTool?.label ?: "DayCalcy",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        if (selectedTool == MainTab.VALUE_TRACKER) {
                            IconButton(
                                onClick = {
                                    menuExpanded = false
                                    historyEntry = null
                                    creatingTracker = false
                                    returnTool = MainTab.VALUE_TRACKER
                                    toolScrollStates[MainTab.TRACKERS] = ScrollState(0)
                                    selectedTool = MainTab.TRACKERS
                                },
                                modifier = Modifier.size(48.dp).semantics {
                                    contentDescription = "Saved Trackers"
                                }
                            ) {
                                // A simple, theme-aware saved-list icon matching the app bar.
                                val savedTrackersIconColor = MaterialTheme.colorScheme.onSurface
                                androidx.compose.foundation.Canvas(modifier = Modifier.size(22.dp)) {
                                    val iconColor = savedTrackersIconColor
                                    val stroke = 1.8.dp.toPx()
                                    val left = size.width * 0.18f
                                    val right = size.width * 0.82f
                                    val top = size.height * 0.14f
                                    val bottom = size.height * 0.86f
                                    drawRoundRect(
                                        color = iconColor,
                                        topLeft = androidx.compose.ui.geometry.Offset(left, top),
                                        size = androidx.compose.ui.geometry.Size(right - left, bottom - top),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
                                    )
                                    for (line in 0..2) {
                                        val y = size.height * (0.36f + line * 0.17f)
                                        drawLine(
                                            color = iconColor,
                                            start = androidx.compose.ui.geometry.Offset(size.width * 0.32f, y),
                                            end = androidx.compose.ui.geometry.Offset(size.width * 0.69f, y),
                                            strokeWidth = stroke,
                                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                                        )
                                    }
                                }
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                val dotsColor = MaterialTheme.colorScheme.onSurface
                                androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
                                    val dotRadius = 1.8.dp.toPx()
                                    val centerX = size.width / 2f
                                    val spacing = size.height / 4f
                                    for (index in 1..3) {
                                        drawCircle(
                                            color = dotsColor,
                                            radius = dotRadius,
                                            center = androidx.compose.ui.geometry.Offset(
                                                centerX,
                                                spacing * index
                                            )
                                        )
                                    }
                                }
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                modifier = Modifier
                                    .width(144.dp)
                                    .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.65f).dp),
                                shape = RoundedCornerShape(18.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                tonalElevation = 0.dp,
                                shadowElevation = 4.dp,
                                border = androidx.compose.foundation.BorderStroke(
                                    0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                )
                            ) {
                                DropdownMenuItem(
                                    text = { Text("System Default") },
                                    onClick = {
                                        (context as? MainActivity)?.applySystemBarAppearance(ThemeMode.SYSTEM)
                                        themeMode = ThemeMode.SYSTEM
                                        saveThemeMode(context, ThemeMode.SYSTEM)
                                        menuExpanded = false
                                    },
                                    modifier = Modifier.height(40.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                )
                                DropdownMenuItem(
                                    text = { Text("Light") },
                                    onClick = {
                                        (context as? MainActivity)?.applySystemBarAppearance(ThemeMode.LIGHT)
                                        themeMode = ThemeMode.LIGHT
                                        saveThemeMode(context, ThemeMode.LIGHT)
                                        menuExpanded = false
                                    },
                                    modifier = Modifier.height(40.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                )
                                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                val rememberedDarkVariant = remember(darkVariantRefresh) {
                                    if (prefs.getString(LAST_DARK_THEME_KEY, ThemeMode.DARK.name) == ThemeMode.AMOLED.name) {
                                        ThemeMode.AMOLED
                                    } else {
                                        ThemeMode.DARK
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(40.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        rememberedDarkVariant.label(),
                                        modifier = Modifier.weight(1f)
                                            .clickable {
                                                (context as? MainActivity)?.applySystemBarAppearance(rememberedDarkVariant)
                                                themeMode = rememberedDarkVariant
                                                saveThemeMode(context, rememberedDarkVariant)
                                                menuExpanded = false
                                            }
                                            .padding(start = 12.dp),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    IconButton(
                                        onClick = {
                                            val nextVariant = if (rememberedDarkVariant == ThemeMode.AMOLED) ThemeMode.DARK else ThemeMode.AMOLED
                                            prefs.edit().putString(LAST_DARK_THEME_KEY, nextVariant.name).apply()
                                            darkVariantRefresh++
                                            if (themeMode == ThemeMode.DARK || themeMode == ThemeMode.AMOLED) {
                                                themeMode = nextVariant
                                                (context as? MainActivity)?.applySystemBarAppearance(nextVariant)
                                                saveThemeMode(context, nextVariant)
                                            } else {
                                                DateReminderWidget.updateAll(context)
                                                TrackerWidgetProvider.updateAll(context)
                                            }
                                        },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Text(">", style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("About") },
                                    onClick = { menuExpanded = false; showAbout = true },
                                    modifier = Modifier.height(40.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                )
                            }
                        }
                    }
                    )
                }
            }
        ) { padding ->
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(contentScrollState)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (selectedTool == null) {
                    HomeScreen(onSelect = {
                        historyEntry = null
                        returnTool = null
                        // Opening a section from Home is a fresh visit, so start at its top.
                        toolScrollStates[it] = ScrollState(0)
                        selectedTool = it
                    })
                } else {
                    CompositionLocalProvider(LocalCalculatorStatePersistenceEnabled provides (historyEntry == null)) {
                    // Historical entries are temporary previews. Give each preview its own
                    // composition state so returning to a calculator restores its saved inputs.
                    key(selectedTool, historyEntry?.id) {
                    when (selectedTool) {
                        MainTab.AGE -> AgeScreen(historyEntry)
                        MainTab.DIFFERENCE -> DateDifferenceScreen(holidays, { showHolidaySettings = true }, historyEntry)
                        MainTab.ADD_SUBTRACT -> AddSubtractScreen(holidays, { showHolidaySettings = true }, historyEntry)
                        MainTab.VALUE_TRACKER -> ValueTrackerScreen(
                            historyEntry = historyEntry,
                            isTrackerEditor = historyEntry?.let { entry -> TrackerStore.load(context).any { it.id == entry.id } } == true,
                            onOpenSavedTrackers = {
                                historyEntry = null
                                creatingTracker = false
                                toolScrollStates[MainTab.TRACKERS] = ScrollState(0)
                                selectedTool = MainTab.TRACKERS
                            },
                            onTrackerSaved = {
                                historyEntry = null
                                creatingTracker = false
                                returnTool = null
                                toolScrollStates[MainTab.TRACKERS] = ScrollState(0)
                                selectedTool = MainTab.TRACKERS
                            }
                        )
                        MainTab.COUNTER -> DayCounterScreen(holidays, { showHolidaySettings = true }, historyEntry)
                        MainTab.WEEKDAY -> DayOfWeekScreen(historyEntry)
                        MainTab.DURATION -> DurationCalculatorScreen(darkTheme, historyEntry)
                        MainTab.REMINDER -> DateReminderScreen(
                            darkTheme = darkTheme,
                            initialReminderId = calendarReminderId,
                            onInitialReminderHandled = { calendarReminderId = null },
                            startNewForm = startNewReminderForm,
                            onNewFormHandled = { startNewReminderForm = false },
                            snackbarHost = snackbarHostState
                        )
                        MainTab.CALENDAR -> CalendarScreen(
                            month = calendarMonth,
                            selectedDate = calendarSelectedDate,
                            onMonthChanged = { calendarMonth = it },
                            onSelectedDateChanged = { calendarSelectedDate = it },
                            onOpenReminder = { reminderId ->
                                returnTool = MainTab.CALENDAR
                                historyEntry = null
                                // Calendar's reminder shortcut opens Reminder at the top.
                                toolScrollStates[MainTab.REMINDER] = ScrollState(0)
                                selectedTool = MainTab.REMINDER
                                // Open the Date Reminder section only; do not enter edit mode.
                                calendarReminderId = reminderId
                            },
                            onOpenHistory = { entry ->
                                if (entry == null) {
                                    historyEntry = null
                                    returnTool = MainTab.CALENDAR
                                    // Opening History from Calendar is a fresh visit.
                                    toolScrollStates[MainTab.HISTORY] = ScrollState(0)
                                    selectedTool = MainTab.HISTORY
                                } else {
                                    historyEntry = entry
                                    returnTool = MainTab.CALENDAR
                                    val targetTool = when (entry.type) {
                                        HistoryType.AGE -> MainTab.AGE
                                        HistoryType.DIFFERENCE -> MainTab.DIFFERENCE
                                        HistoryType.ADD_SUBTRACT -> MainTab.ADD_SUBTRACT
                                        HistoryType.COUNTER -> MainTab.COUNTER
                                        HistoryType.WEEKDAY -> MainTab.WEEKDAY
                                        HistoryType.DURATION -> MainTab.DURATION
                                        HistoryType.VALUE_TRACKER -> MainTab.VALUE_TRACKER
                                    }
                                    // A newly opened history preview starts at the top.
                                    toolScrollStates[targetTool] = ScrollState(0)
                                    selectedTool = targetTool
                                }
                            }
                        )
                        MainTab.TRACKERS -> TrackersScreen(
                            onCreate = {
                                historyEntry = null
                                returnTool = MainTab.TRACKERS
                                creatingTracker = true
                                toolScrollStates[MainTab.VALUE_TRACKER] = ScrollState(0)
                                selectedTool = MainTab.VALUE_TRACKER
                            },
                            onOpen = { tracker ->
                                creatingTracker = false
                                historyEntry = HistoryEntry(tracker.id, HistoryType.VALUE_TRACKER, tracker.createdAt, tracker.summary, tracker.details, tracker.payload)
                                returnTool = MainTab.TRACKERS
                                toolScrollStates[MainTab.VALUE_TRACKER] = ScrollState(0)
                                selectedTool = MainTab.VALUE_TRACKER
                            }
                        )
                        MainTab.HISTORY -> HistoryScreen(onReopen = { entry ->
                            historyEntry = entry
                            returnTool = MainTab.HISTORY
                            val targetTool = when (entry.type) {
                                HistoryType.AGE -> MainTab.AGE
                                HistoryType.DIFFERENCE -> MainTab.DIFFERENCE
                                HistoryType.ADD_SUBTRACT -> MainTab.ADD_SUBTRACT
                                HistoryType.COUNTER -> MainTab.COUNTER
                                HistoryType.WEEKDAY -> MainTab.WEEKDAY
                                HistoryType.DURATION -> MainTab.DURATION
                                HistoryType.VALUE_TRACKER -> MainTab.VALUE_TRACKER
                            }
                            // A newly opened history preview starts at the top.
                            toolScrollStates[targetTool] = ScrollState(0)
                            selectedTool = targetTool
                        })
                        MainTab.TODOS -> TodoScreen(
                            scrollState = contentScrollState,
                            snackbarHost = snackbarHostState,
                            focusAddBox = startTodoFocus,
                            onFocusAddBoxHandled = { startTodoFocus = false }
                        )
                        MainTab.CHANGELOG -> ChangelogScreen()
                        null -> Unit
                    }
                    }
                    }
                }
                // Keep the navigation bar transparent while reserving only the
                // safe bottom gesture/button area inside the scrollable content.
                // This prevents the last Home cards from being covered without
                // turning the transparent navigation area into a separate bar.
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }

        if (showBackup) {
            BackupDialog(onDismiss = { showBackup = false })
        }

        if (showAbout) {
            AboutDialog(
                darkTheme = darkTheme,
                onDismiss = { showAbout = false },
                onOpenChangelog = {
                    returnToAboutFromChangelog = true
                    showAbout = false
                    selectedTool = MainTab.CHANGELOG
                }
            )
        }

        if (showHolidaySettings) {
            HolidaySettingsDialog(
                holidays = holidays,
                onDismiss = { showHolidaySettings = false },
                onSave = {
                    holidays = it.sortedWith(compareBy<Holiday> { h -> h.month }.thenBy { h -> h.day })
                    saveHolidays(context, holidays)
                    showHolidaySettings = false
                }
            )
        }
    }
}

@Composable
private fun HomeScreen(onSelect: (MainTab) -> Unit) {
    Text("Calculate dates easily", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(18.dp))
    ToolCard("Age Calculator", "Find your exact age", "01", onClick = { onSelect(MainTab.AGE) })
    ToolCard("Date Difference", "Find days between dates", "02", onClick = { onSelect(MainTab.DIFFERENCE) })
    ToolCard("Add / Subtract Date", "Calculate a new date", "03", onClick = { onSelect(MainTab.ADD_SUBTRACT) })
    ToolCard("Day Counter", "Count days from a date", "04", onClick = { onSelect(MainTab.COUNTER) })
    ToolCard("Day of Week", "Find the weekday for any date", "05", onClick = { onSelect(MainTab.WEEKDAY) })
    ToolCard("Duration Calculator", "Find time between dates", "06", onClick = { onSelect(MainTab.DURATION) })
    ToolCard("Value Tracker", "Track value over time", "07", onClick = { onSelect(MainTab.VALUE_TRACKER) })
    ToolCard("To-do List", "Check off tasks, add a widget", "08", onClick = { onSelect(MainTab.TODOS) }, iconRes = R.drawable.ic_todo)
    ReminderToolCard(onClick = { onSelect(MainTab.REMINDER) })

    Spacer(Modifier.height(14.dp))
    Text(
        "Works offline • Simple and private",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    )
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(Modifier.weight(1f))
        Text("Tools", modifier = Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        HorizontalDivider(Modifier.weight(1f))
    }
    Spacer(Modifier.height(8.dp))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val useTwoColumns = maxWidth >= 400.dp && LocalConfiguration.current.fontScale <= 1.15f
        if (useTwoColumns) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CompactToolCard("Calendar", "Browse dates", R.drawable.ic_calendar, Modifier.weight(1f)) { onSelect(MainTab.CALENDAR) }
                    CompactToolCard("History", "Your calculations", R.drawable.ic_history, Modifier.weight(1f)) { onSelect(MainTab.HISTORY) }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactToolCard("Calendar", "Browse dates", R.drawable.ic_calendar, Modifier.fillMaxWidth()) { onSelect(MainTab.CALENDAR) }
                CompactToolCard("History", "Your calculations", R.drawable.ic_history, Modifier.fillMaxWidth()) { onSelect(MainTab.HISTORY) }
            }
        }
    }
}

@Composable
private fun ToolCard(title: String, subtitle: String, number: String, onClick: () -> Unit, iconRes: Int? = null) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
                if (iconRes != null) {
                    Icon(painterResource(iconRes), contentDescription = title, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(10.dp).size(28.dp))
                } else {
                    Text(number, modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ReminderToolCard(onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
                Icon(painterResource(R.drawable.ic_reminder), contentDescription = "Reminder", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(10.dp).size(28.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Date Reminder", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text("Remember important dates", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CompactToolCard(title: String, subtitle: String, iconRes: Int, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(11.dp), color = MaterialTheme.colorScheme.surface) {
                Icon(painterResource(iconRes), contentDescription = title, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(8.dp).size(28.dp))
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun ThemeMode.label(full: Boolean = false): String = when (this) {
    ThemeMode.SYSTEM -> if (full) "System Default" else "System"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
    ThemeMode.AMOLED -> "AMOLED"
}

/**
 * Simple icons drawn as shapes instead of text characters. A character such as "←" is placed by the
 * phone's font, so inside a round button it can sit off-centre on some devices and the press
 * highlight then looks misplaced. A drawn icon is centred identically everywhere.
 */
internal enum class GlyphKind { BACK, CHEVRON_LEFT, CHEVRON_RIGHT, CLOSE }

@Composable
internal fun GlyphIcon(kind: GlyphKind, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 24.dp, color: Color = LocalContentColor.current, stroke: androidx.compose.ui.unit.Dp = 2.dp) {
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        val u = this.size.width / 24f
        val strokeWidth = stroke.toPx()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(x1 * u, y1 * u),
            end = androidx.compose.ui.geometry.Offset(x2 * u, y2 * u),
            strokeWidth = strokeWidth,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
        when (kind) {
            GlyphKind.BACK -> { line(0.75f, 12f, 22.5f, 12f); line(5.85f, 6.9f, 0.75f, 12f); line(0.75f, 12f, 5.85f, 17.1f) }
            GlyphKind.CHEVRON_LEFT -> { line(15f, 5f, 8f, 12f); line(8f, 12f, 15f, 19f) }
            GlyphKind.CHEVRON_RIGHT -> { line(9f, 5f, 16f, 12f); line(16f, 12f, 9f, 19f) }
            GlyphKind.CLOSE -> { line(6.7f, 6.7f, 17.3f, 17.3f); line(17.3f, 6.7f, 6.7f, 17.3f) }
        }
    }
}

/**
 * Text label next to a Checkbox or RadioButton that can be tapped too. The press highlight is a soft
 * rounded shape with room around the text, and the text stays exactly where it was.
 */
@Composable
internal fun ClickableLabel(text: String, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .offset(x = (-6).dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp)
    )
}

/** Something that would make a reminder late or invisible. Shared by the Date Reminder form and the To-do sheet. */
internal enum class ReminderPermissionIssue { NOTIFICATIONS_OFF, EXACT_ALARMS_OFF }

/** The most important permission problem right now (notifications first), or null when all is well. */
internal fun reminderPermissionIssue(context: android.content.Context): ReminderPermissionIssue? {
    val notifications = context.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    if (!notifications.areNotificationsEnabled()) return ReminderPermissionIssue.NOTIFICATIONS_OFF
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        val alarms = context.getSystemService(android.content.Context.ALARM_SERVICE) as android.app.AlarmManager
        if (!alarms.canScheduleExactAlarms()) return ReminderPermissionIssue.EXACT_ALARMS_OFF
    }
    return null
}

internal fun openReminderPermissionSettings(context: android.content.Context, issue: ReminderPermissionIssue) {
    val intent = when (issue) {
        ReminderPermissionIssue.EXACT_ALARMS_OFF ->
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                    .setData(android.net.Uri.parse("package:${context.packageName}"))
            } else null
        ReminderPermissionIssue.NOTIFICATIONS_OFF ->
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(android.net.Uri.parse("package:${context.packageName}"))
            }
    } ?: return
    if (context !is android.app.Activity) intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/**
 * Soft heads-up card shown in the reminder forms (never red: nothing here blocks Save).
 * Notifications off uses the main text colour because reminders cannot show at all; exact alarms off is muted.
 */
@Composable
internal fun ReminderPermissionNote(issue: ReminderPermissionIssue, onFix: () -> Unit) {
    val (text, action, strong) = when (issue) {
        ReminderPermissionIssue.NOTIFICATIONS_OFF ->
            Triple("Notifications are off, so reminders can't show.", "Turn on", true)
        ReminderPermissionIssue.EXACT_ALARMS_OFF ->
            Triple("Reminders may arrive a few minutes late. Allow “Alarms & reminders” for on-time alerts.", "Allow", false)
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = if (strong) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onFix) { Text(action) }
        }
    }
}

/** Makes a full-width item [amount] wider on both sides without changing the space it takes in the layout. */
internal fun Modifier.bleedHorizontally(amount: androidx.compose.ui.unit.Dp): Modifier = this.layout { measurable, constraints ->
    val extra = amount.roundToPx() * 2
    val width = constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = width + extra, maxWidth = width + extra))
    layout(width, placeable.height) { placeable.place(-extra / 2, 0) }
}

@Composable
internal fun DateSelector(
    title: String,
    state: DateInputState,
    onChanged: (DateInputState) -> Unit,
    allowToday: Boolean = true
) {
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(7.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DateChoiceBox("Day", state.day?.toString() ?: "—", Modifier.weight(0.85f)) { dialog = "day" }
        DateChoiceBox("Month", state.month?.let { monthNames[it - 1].take(3) } ?: "—", Modifier.weight(1.15f)) { dialog = "month" }
        DateChoiceBox("Year", state.year?.toString() ?: "—", Modifier.weight(1.35f)) { dialog = "year" }
    }
    if (allowToday) {
        TextButton(
            onClick = { onChanged(DateInputState.from(LocalDate.now())) },
            modifier = Modifier.offset(x = (-10).dp),
            contentPadding = PaddingValues(horizontal = 10.dp)
        ) {
            Text("Use Today")
        }
    }

    when (dialog) {
        "month" -> SelectionDialog("Select month", monthNames, state.month ?: LocalDate.now().monthValue, { it + 1 }, { dialog = null }) {
            val newMonth = it + 1
            val newDay = state.day?.let { d -> minOf(d, daysInMonth(state.year ?: LocalDate.now().year, newMonth)) }
            onChanged(state.copy(month = newMonth, day = newDay)); dialog = null
        }
        "day" -> {
            val maxDay = daysInMonth(state.year ?: LocalDate.now().year, state.month ?: LocalDate.now().monthValue)
            SelectionDialog("Select day", (1..maxDay).map { it.toString() }, state.day ?: 1, { it + 1 }, { dialog = null }) {
                onChanged(state.copy(day = it + 1)); dialog = null
            }
        }
        "year" -> YearSelectionDialog(state.year ?: LocalDate.now().year, { year ->
            val newDay = state.day?.let { minOf(it, daysInMonth(year, state.month ?: LocalDate.now().monthValue)) }
            onChanged(state.copy(year = year, day = newDay)); dialog = null
        }, { dialog = null })
    }
}

@Composable
private fun DateChoiceBox(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedCard(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionDialog(title: String, items: List<String>, selected: Int, selectedIndex: (Int) -> Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    // Same look as a standard dialog, but with tight padding so there is no empty space
    // between the list and the Close button or below it.
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation
        ) {
            Column(Modifier.padding(start = 24.dp, top = 20.dp, end = 24.dp, bottom = 4.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = AlertDialogDefaults.titleContentColor
                )
                Spacer(Modifier.height(10.dp))
                // Compact list: short rows, about five and a half visible, scrolled so the
                // current selection is in view.
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = (items.indices.firstOrNull { selectedIndex(it) == selected } ?: 0)
                        .let { (it - 2).coerceAtLeast(0) }
                )
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 226.dp), state = listState) {
                    itemsIndexed(items) { index, item ->
                        val actual = selectedIndex(index)
                        Row(
                            Modifier.fillMaxWidth().height(40.dp).clickable { onSelect(index) }.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            RadioButton(selected = actual == selected, onClick = { onSelect(index) })
                        }
                        HorizontalDivider()
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun YearSelectionDialog(selected: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(selected.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select year", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(4) },
                    label = { Text("Year") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Spacer(Modifier.height(8.dp))
                Text("Enter a 4-digit year, then tap Done.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { text.toIntOrNull()?.takeIf { it in 1..9999 }?.let(onSelect) }) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun daysInMonth(year: Int, month: Int): Int = try { LocalDate.of(year, month, 1).lengthOfMonth() } catch (_: Exception) { 31 }

@Composable
fun AgeScreen(historyEntry: HistoryEntry? = null) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val today = LocalDate.now()
    var dob by rememberPersistentState("age.dob", DateInputState(), ::encodeDateInput, ::decodeDateInput)
    var ageAt by rememberPersistentState("age.ageAt", DateInputState.from(today), ::encodeDateInput, ::decodeDateInput)
    var hasAgeAt by rememberPersistentState("age.hasAgeAt", true, { it.toString() }, { it.toBooleanStrictOrNull() ?: true })
    var calculated by rememberPersistentState("age.calculated", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })

    Text("Age Calculator", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Calculate exact age in years, months, weeks, days, hours, minutes and seconds.", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(14.dp))
    DateSelector("Date of Birth", dob, { dob = it; calculated = false })
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(hasAgeAt, { hasAgeAt = it; calculated = false })
        ClickableLabel("Calculate age at a specific date") { hasAgeAt = !hasAgeAt; calculated = false }
    }
    if (hasAgeAt) DateSelector("Age at", ageAt, { ageAt = it; calculated = false }, allowToday = true)
    else TextButton(onClick = { ageAt = DateInputState.from(today); hasAgeAt = true }) { Text("Use today") }

    val birth = dob.toDate()
    val at = if (hasAgeAt) ageAt.toDate() else today
    val ageDatesValid = birth != null && at != null && !birth.isAfter(at)
    LaunchedEffect(historyEntry?.id) {
        if (historyEntry?.type == HistoryType.AGE) {
            parseDatePayload(historyEntry.payload, "dob")?.let { dob = DateInputState.from(it) }
            parseDatePayload(historyEntry.payload, "ageAt")?.let { ageAt = DateInputState.from(it) }
            hasAgeAt = JSONObject(historyEntry.payload).optBoolean("hasAgeAt", true)
            calculated = true
        }
    }
    LaunchedEffect(calculated) {
        if (calculated && historyEntry == null && birth != null && at != null && !birth.isAfter(at)) {
            val period = exactAgePeriod(birth, at)
            val summary = "${period.years} ${unit(period.years, "year")} ${period.months} ${unit(period.months, "month")} ${period.days} ${unit(period.days, "day")}"
            val details = "${formatDate(birth)} → ${formatDate(at)}\n$summary"
            val payload = JSONObject().put("dob", birth.toString()).put("ageAt", at.toString()).put("hasAgeAt", hasAgeAt).toString()
            val id = HistoryStore.nextId(context)
            HistoryStore.addCalculationUnlessAlreadyLatest(context, HistoryEntry(id, HistoryType.AGE, id, summary, details, payload))
        }
    }
    Spacer(Modifier.height(8.dp))
    Button(
        onClick = { if (ageDatesValid) calculated = true },
        enabled = ageDatesValid,
        modifier = Modifier.fillMaxWidth()
    ) { Text("Calculate") }
    if (birth != null && at != null && calculated) {
        Spacer(Modifier.height(12.dp))
        if (birth.isAfter(at)) ErrorText("Date of birth cannot be after the age-at date.")
        else {
            val period = exactAgePeriod(birth, at)
            val days = ChronoUnit.DAYS.between(birth, at)
            // Birthday is always derived from the Date of Birth, while the countdown
            // is measured from the selected "Age at" date. The weekday is calculated
            // directly from that actual upcoming birthday date (never from the
            // Age-at date), so the displayed weekday cannot drift to the wrong date.
            val next = nextBirthday(birth, at)
            val daysToNext = ChronoUnit.DAYS.between(at, next)
            val untilBirthday = Period.between(at, next)
            val birthdayMonths = untilBirthday.years * 12L + untilBirthday.months
            val birthdayDuration = "${birthdayMonths} ${unit(birthdayMonths, "month")} ${untilBirthday.days} ${unit(untilBirthday.days, "day")}"
            val birthdayDateText = "${formatDate(next)} • ${dayName(next)}"
            val ageText = "${period.years} ${unit(period.years, "year")} ${period.months} ${unit(period.months, "month")} ${period.days} ${unit(period.days, "day")}"
            val ageMonthsText = "or ${period.years * 12L + period.months} ${unit(period.years * 12L + period.months, "month")} ${period.days} ${unit(period.days, "day")}"
            val totalTimeText = "$days ${unit(days, "day")}\n" +
                "${days / 7} ${unit(days / 7, "week")} ${days % 7} ${unit(days % 7, "day")} • " +
                "${days * 24} ${unit(days * 24, "hour")} • ${days * 1440} ${unit(days * 1440, "minute")} • " +
                "${days * 86400} ${unit(days * 86400, "second")}"
            val birthdayText = "$birthdayDuration\n" +
                "$daysToNext ${unit(daysToNext, "day")} total • $birthdayDateText"
            ResultCard("Age", ageText, ageMonthsText)
            ResultCard("Total time", totalTimeText.substringBefore("\n"), totalTimeText.substringAfter("\n"))
            ResultCard("Age-at date", formatDate(at), dayName(at))
            ResultCard("Birthday", birthdayText.substringBefore("\n"), birthdayText.substringAfter("\n"))
            ResultActions(
                "Age: $ageText\n$ageMonthsText\n\nTotal time: ${days} ${unit(days, "day")}\n${days / 7} ${unit(days / 7, "week")} ${days % 7} ${unit(days % 7, "day")} • ${days * 24} ${unit(days * 24, "hour")} • ${days * 1440} ${unit(days * 1440, "minute")} • ${days * 86400} ${unit(days * 86400, "second")}\n\nAge-at date: ${formatDate(at)} • ${dayName(at)}\n\nBirthday: $birthdayDuration\n$daysToNext ${unit(daysToNext, "day")} total • $birthdayDateText"
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    OutlinedButton(onClick = { dob = DateInputState(); ageAt = DateInputState.from(today); hasAgeAt = true; calculated = false }, Modifier.fillMaxWidth()) { Text("Clear") }
}

@Composable
private fun DurationCalculatorScreen(darkTheme: Boolean, historyEntry: HistoryEntry? = null) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var startDate by rememberPersistentState("duration.startDate", DateInputState.from(LocalDate.now()), ::encodeDateInput, ::decodeDateInput)
    var endDate by rememberPersistentState("duration.endDate", DateInputState.from(LocalDate.now()), ::encodeDateInput, ::decodeDateInput)
    val initialTime = remember { LocalTime.now().withSecond(0).withNano(0) }
    var startTime by rememberPersistentState("duration.startTime", initialTime, ::encodeTime, ::decodeTime)
    var endTime by rememberPersistentState("duration.endTime", initialTime, ::encodeTime, ::decodeTime)
    var breakEnabled by rememberPersistentState("duration.breakEnabled", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })
    var breakHours by rememberPersistentState("duration.breakHours", "0", { it }, { it })
    var breakMinutes by rememberPersistentState("duration.breakMinutes", "0", { it }, { it })
    var calculated by rememberPersistentState("duration.calculated", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })
    var showStartTimePicker by rememberSaveable { mutableStateOf(false) }
    var showEndTimePicker by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    fun invalidate() {
        calculated = false
        error = null
    }

    val start = startDate.toDate()?.atTime(startTime)
    val end = endDate.toDate()?.atTime(endTime)
    val breakH = breakHours.toLongOrNull()
    val breakM = breakMinutes.toLongOrNull()
    val breakValid = !breakEnabled || (breakH != null && breakM != null && breakH >= 0 && breakM in 0..59)

    LaunchedEffect(historyEntry?.id) {
        if (historyEntry?.type == HistoryType.DURATION) {
            runCatching {
                val o = JSONObject(historyEntry.payload)
                parseDatePayload(historyEntry.payload, "startDate")?.let { startDate = DateInputState.from(it) }
                parseDatePayload(historyEntry.payload, "endDate")?.let { endDate = DateInputState.from(it) }
                startTime = LocalTime.parse(o.optString("startTime"))
                endTime = LocalTime.parse(o.optString("endTime"))
                breakEnabled = o.optBoolean("breakEnabled", false)
                breakHours = o.optLong("breakHours", 0).toString()
                breakMinutes = o.optLong("breakMinutes", 0).toString()
                calculated = true
                error = null
            }
        }
    }

    fun calculate() {
        if (start == null || end == null) {
            error = "Enter valid start and end dates."
            calculated = false
            return
        }
        if (end.isBefore(start)) {
            error = "End date and time must be on or after the start date and time."
            calculated = false
            return
        }
        if (!breakValid) {
            error = "Break minutes must be between 0 and 59."
            calculated = false
            return
        }
        val rawMinutes = ChronoUnit.MINUTES.between(start, end)
        val breakTotal = if (breakEnabled) breakH!! * 60L + breakM!! else 0L
        if (breakTotal > rawMinutes) {
            error = "Break time cannot be longer than the total duration."
            calculated = false
            return
        }
        error = null
        calculated = true
    }

    Text("Duration Calculator", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Find time between dates", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(14.dp))

    DateSelector("Start Date", startDate, { startDate = it; invalidate() })
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = { showStartTimePicker = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Start Time: ${formattedTime(startTime)}")
    }

    Spacer(Modifier.height(12.dp))
    DateSelector("End Date", endDate, { endDate = it; invalidate() })
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = { showEndTimePicker = true }, modifier = Modifier.fillMaxWidth()) {
        Text("End Time: ${formattedTime(endTime)}")
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = breakEnabled, onCheckedChange = { breakEnabled = it; invalidate() })
        ClickableLabel("Add break") { breakEnabled = !breakEnabled; invalidate() }
    }

    if (breakEnabled) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = breakHours,
                onValueChange = { value -> breakHours = value.filter(Char::isDigit).take(4); invalidate() },
                label = { Text("Hours") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = breakMinutes,
                onValueChange = { value -> breakMinutes = value.filter(Char::isDigit).take(2); invalidate() },
                label = { Text("Minutes") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
        }
    }

    Spacer(Modifier.height(10.dp))
    Button(onClick = { calculate() }, modifier = Modifier.fillMaxWidth()) { Text("Calculate") }

    error?.let {
        Spacer(Modifier.height(8.dp))
        ErrorText(it)
    }

    if (calculated && error == null && start != null && end != null) {
        val rawMinutes = ChronoUnit.MINUTES.between(start, end)
        val breakTotal = if (breakEnabled) breakH!! * 60L + breakM!! else 0L
        val totalMinutes = rawMinutes - breakTotal
        val days = totalMinutes / 1440L
        val hours = (totalMinutes % 1440L) / 60L
        val minutes = totalMinutes % 60L
        val totalHours = totalMinutes / 60L
        val durationMain = buildList {
            if (days > 0) add("$days ${unit(days, "day")}")
            if (hours > 0) add("$hours ${unit(hours, "hour")}")
            if (minutes > 0 || (days == 0L && hours == 0L)) add("$minutes ${unit(minutes, "minute")}")
        }.joinToString(" ")
        val totalHoursText = "$totalHours ${unit(totalHours, "hour")} $minutes ${unit(minutes, "minute")}"
        val breakText = if (breakEnabled) "\nBreak: $breakH ${unit(breakH!!, "hour")} $breakM ${unit(breakM!!, "minute")}" else ""
        val summary = durationMain
        val details = "${formatDate(start.toLocalDate())} • ${formattedTime(start.toLocalTime())} → ${formatDate(end.toLocalDate())} • ${formattedTime(end.toLocalTime())}$breakText\n$durationMain\n$totalHoursText"

        LaunchedEffect(calculated, historyEntry?.id, totalMinutes, breakEnabled, breakH, breakM) {
            if (historyEntry == null) {
                val id = HistoryStore.nextId(context)
                val payload = JSONObject()
                    .put("startDate", start.toLocalDate().toString())
                    .put("endDate", end.toLocalDate().toString())
                    .put("startTime", start.toLocalTime().toString())
                    .put("endTime", end.toLocalTime().toString())
                    .put("breakEnabled", breakEnabled)
                    .put("breakHours", breakH ?: 0)
                    .put("breakMinutes", breakM ?: 0)
                    .toString()
                HistoryStore.addCalculationUnlessAlreadyLatest(context, HistoryEntry(id, HistoryType.DURATION, id, summary, details, payload))
            }
        }

        Spacer(Modifier.height(10.dp))
        val resultSub = if (breakEnabled) {
            "Break: $breakH ${unit(breakH!!, "hour")} $breakM ${unit(breakM!!, "minute")} • Total: $totalHoursText"
        } else {
            "Total: $totalHoursText"
        }
        ResultCard("Duration", durationMain, resultSub)
        ResultActions("Duration: $durationMain\nTotal: $totalHoursText\n$details")
    }

    Spacer(Modifier.height(10.dp))
    OutlinedButton(
        onClick = {
            val today = LocalDate.now()
            val currentTime = LocalTime.now().withSecond(0).withNano(0)
            startDate = DateInputState.from(today)
            endDate = DateInputState.from(today)
            startTime = currentTime
            endTime = currentTime
            breakEnabled = false
            breakHours = "0"
            breakMinutes = "0"
            calculated = false
            error = null
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text("Reset") }

    if (showStartTimePicker || showEndTimePicker) {
        val isStart = showStartTimePicker
        val pickerTheme = if (darkTheme) R.style.Theme_DayCalculator_TimePicker_Dark else R.style.Theme_DayCalculator_TimePicker_Light
        val pickerContext = remember(darkTheme) { ContextThemeWrapper(context, pickerTheme) }
        DisposableEffect(isStart, darkTheme) {
            val current = if (isStart) startTime else endTime
            val dialog = android.app.TimePickerDialog(
                pickerContext,
                { _, hour, minute ->
                    if (isStart) startTime = LocalTime.of(hour, minute) else endTime = LocalTime.of(hour, minute)
                    invalidate()
                    if (isStart) showStartTimePicker = false else showEndTimePicker = false
                },
                current.hour,
                current.minute,
                false
            )
            dialog.setOnDismissListener { if (isStart) showStartTimePicker = false else showEndTimePicker = false }
            dialog.show()
            onDispose { dialog.setOnDismissListener(null); dialog.dismiss() }
        }
    }
}

@Composable
fun DateDifferenceScreen(holidays: List<Holiday>, openSettings: () -> Unit, historyEntry: HistoryEntry? = null) {
    // Calculator.net-style workflow: edit inputs first, then explicitly press Calculate.
    var start by rememberPersistentState("difference.start", DateInputState.from(LocalDate.now()), ::encodeDateInput, ::decodeDateInput)
    var end by rememberPersistentState("difference.end", DateInputState.from(LocalDate.now()), ::encodeDateInput, ::decodeDateInput)
    var includeEnd by rememberPersistentState("difference.includeEnd", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })
    var businessOnly by rememberPersistentState("difference.businessOnly", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })
    var calculated by rememberPersistentState("difference.calculated", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })

    fun invalidateResult() {
        calculated = false
    }

    Text("Days Between Two Dates", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text(
        "Enter your dates, then tap Calculate to see the result.",
        style = MaterialTheme.typography.bodyMedium
    )
    Spacer(Modifier.height(14.dp))

    DateSelector(
        "Start Date",
        start,
        {
            start = it
            invalidateResult()
        }
    )
    Spacer(Modifier.height(8.dp))

    DateSelector(
        "End Date",
        end,
        {
            end = it
            invalidateResult()
        }
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = includeEnd,
            onCheckedChange = {
                includeEnd = it
                invalidateResult()
            }
        )
        ClickableLabel("Include end date") { includeEnd = !includeEnd; invalidateResult() }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = businessOnly,
            onCheckedChange = {
                businessOnly = it
                invalidateResult()
            }
        )
        ClickableLabel("Count business days only") { businessOnly = !businessOnly; invalidateResult() }
    }

    TextButton(
        onClick = openSettings,
        modifier = Modifier.offset(x = (-10).dp),
        contentPadding = PaddingValues(horizontal = 10.dp)
    ) {
        Text("Holiday settings (${holidays.size})")
    }

    val s = start.toDate()
    val e = end.toDate()
    val datesValid = s != null && e != null && !e.isBefore(s)
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(historyEntry?.id) {
        if (historyEntry?.type == HistoryType.DIFFERENCE) {
            val o = JSONObject(historyEntry.payload)
            parseDatePayload(historyEntry.payload, "start")?.let { start = DateInputState.from(it) }
            parseDatePayload(historyEntry.payload, "end")?.let { end = DateInputState.from(it) }
            includeEnd = o.optBoolean("includeEnd", false); businessOnly = o.optBoolean("businessOnly", false); calculated = true
        }
    }
    LaunchedEffect(calculated) {
        if (calculated && historyEntry == null && datesValid) {
            val totalDays = ChronoUnit.DAYS.between(s!!, e!!) + if (includeEnd) 1 else 0
            val holidayCounts = countHolidayDatesBetween(s, e, includeEnd, holidays)
            val weekendDays = countWeekendDays(s, e, includeEnd)
            val businessDays = (totalDays - weekendDays - holidayCounts.weekdayHolidays).coerceAtLeast(0)
            val summary = if (businessOnly) "$businessDays business days" else "$totalDays calendar days"
            val details = "${formatDate(s)} → ${formatDate(e)}\n$summary" +
                if (businessOnly) "\nWeekends and configured weekday holidays excluded." else ""
            val payload = JSONObject().put("start", s.toString()).put("end", e.toString()).put("includeEnd", includeEnd).put("businessOnly", businessOnly).toString()
            val id = HistoryStore.nextId(context)
            HistoryStore.addCalculationUnlessAlreadyLatest(context, HistoryEntry(id, HistoryType.DIFFERENCE, id, summary, details, payload))
        }
    }

    Spacer(Modifier.height(8.dp))

    Button(
        onClick = { if (datesValid) calculated = true },
        enabled = datesValid,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Calculate")
    }

    if (s != null && e != null && e.isBefore(s)) {
        Spacer(Modifier.height(8.dp))
        ErrorText("End date must be on or after the start date.")
    }

    if (calculated && datesValid) {
        Spacer(Modifier.height(10.dp))

        val totalDays = ChronoUnit.DAYS.between(s!!, e!!) + if (includeEnd) 1 else 0
        val period = if (includeEnd) Period.between(s, e.plusDays(1)) else Period.between(s, e)
        val holidayCounts = countHolidayDatesBetween(s, e, includeEnd, holidays)
        val weekend = countWeekendDays(s, e, includeEnd)
        val weekdays = totalDays - weekend
        val business = (weekdays - holidayCounts.weekdayHolidays).coerceAtLeast(0)
        val displayed = if (businessOnly) business else totalDays

        ResultCard(
            "Result",
            "${period.years} ${unit(period.years, "year")} ${period.months} ${unit(period.months, "month")} ${period.days} ${unit(period.days, "day")}",
            "${formatDate(s)} → ${formatDate(e)}"
        )
        ResultCard(
            "Total",
            "$displayed days",
            "${totalDays / 7} ${unit(totalDays / 7, "week")} ${totalDays % 7} ${unit(totalDays % 7, "day")} • " +
                "${period.years * 12L + period.months} ${unit(period.years * 12L + period.months, "month")} ${period.days} ${unit(period.days, "day")}"
        )
        ResultCard(
            "Workdays",
            "$business business days",
            "$weekdays weekdays • $weekend weekend days • ${holidayCounts.totalHolidays} configured holidays"
        )
        ResultCard(
            "Days of week",
            "${dayName(s)} → ${dayName(e)}",
            "Start: ${formatDate(s)} • End: ${formatDate(e)}"
        )
        ResultActions(
            "Result: ${period.years} ${unit(period.years, "year")} ${period.months} ${unit(period.months, "month")} ${period.days} ${unit(period.days, "day")}\n${formatDate(s)} → ${formatDate(e)}\n\nTotal: $displayed days\n${totalDays / 7} ${unit(totalDays / 7, "week")} ${totalDays % 7} ${unit(totalDays % 7, "day")} • ${period.years * 12L + period.months} ${unit(period.years * 12L + period.months, "month")} ${period.days} ${unit(period.days, "day")}\n\nWorkdays: $business business days\n$weekdays weekdays • $weekend weekend days • ${holidayCounts.totalHolidays} configured holidays\n\nDays of week: ${dayName(s)} → ${dayName(e)}\nStart: ${formatDate(s)} • End: ${formatDate(e)}"
        )
    }

    Spacer(Modifier.height(10.dp))

    OutlinedButton(
        onClick = {
            start = DateInputState.from(LocalDate.now())
            end = DateInputState.from(LocalDate.now())
            includeEnd = false
            businessOnly = false
            calculated = false
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Reset")
    }
}

@Composable
private fun ValueTrackerScreen(historyEntry: HistoryEntry? = null, isTrackerEditor: Boolean = false, onOpenSavedTrackers: () -> Unit = {}, onTrackerSaved: () -> Unit = {}) {
    val today = LocalDate.now()
    var start by rememberPersistentState("valueTracker.start", DateInputState.from(today), ::encodeDateInput, ::decodeDateInput)
    var target by rememberPersistentState("valueTracker.target", DateInputState.from(today), ::encodeDateInput, ::decodeDateInput)
    var startingValue by rememberPersistentState("valueTracker.startingValue", "", { it }, { it })
    var amount by rememberPersistentState("valueTracker.amount", "", { it }, { it })
    var add by rememberPersistentState("valueTracker.add", true, { it.toString() }, { it.toBooleanStrictOrNull() ?: true })
    var frequency by rememberPersistentState(
        "valueTracker.frequency", "Daily", { it },
        { saved -> if (saved in setOf("Daily", "Weekly", "Monthly", "Every few days")) saved else "Daily" }
    )
    var customDays by rememberPersistentState("valueTracker.customDays", "", { it }, { it })
    var unit by rememberPersistentState("valueTracker.unit", "", { it }, { it })
    var calculated by rememberPersistentState("valueTracker.calculated", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })
    var frequencyMenu by remember { mutableStateOf(false) }
    var showSaveTracker by remember { mutableStateOf(false) }
    var showDeleteTrackerConfirm by remember { mutableStateOf(false) }
    var showAdjustValueDialog by remember { mutableStateOf(false) }
    var showAdjustmentHistoryDialog by remember { mutableStateOf(false) }
    var adjustmentAmount by remember { mutableStateOf("") }
    var adjustmentAdd by remember { mutableStateOf(true) }
    var trackerName by remember { mutableStateOf("") }
    var trackerTargetValue by remember { mutableStateOf("") }
    var savedTrackerTargetDate by remember { mutableStateOf<LocalDate?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(historyEntry?.id) {
        if (historyEntry?.type == HistoryType.VALUE_TRACKER) {
            val o = JSONObject(historyEntry.payload)
            parseDatePayload(historyEntry.payload, "startDate")?.let { start = DateInputState.from(it) }
            parseDatePayload(historyEntry.payload, "targetDate")?.let { target = DateInputState.from(it) }
            startingValue = o.optString("startingValue", "")
            amount = o.optString("amount", "")
            add = o.optBoolean("add", true)
            frequency = o.optString("frequency", "Daily")
            customDays = o.optString("customDays", "")
            unit = o.optString("unit", "")
            trackerTargetValue = if (o.isNull("trackerTargetValue")) "" else o.optString("trackerTargetValue", "")
            savedTrackerTargetDate = runCatching { LocalDate.parse(o.optString("savedTrackerTargetDate")) }.getOrNull()
            calculated = true
        }
    }

    Text("Value Tracker", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Calculate how a value changes over time.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    DateSelector("Start Date", start, { start = it; calculated = false }, allowToday = true)
    Spacer(Modifier.height(8.dp))
    DateSelector("Target Date", target, { target = it; calculated = false }, allowToday = true)
    val selectedStartDate = start.toDate()
    val selectedTargetDate = target.toDate()
    val dateRangeInvalid = selectedStartDate != null && selectedTargetDate != null && selectedTargetDate.isBefore(selectedStartDate)
    if (dateRangeInvalid) {
        Spacer(Modifier.height(6.dp))
        ErrorText("Target date must be on or after the start date.")
    }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = amount,
        onValueChange = { amount = it.filter { c -> c.isDigit() || c == '.' }.let { v -> if (v.count { c -> c == '.' } <= 1) v else amount }; calculated = false },
        label = { Text("Value each time") },
        placeholder = { Text("Enter value") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(12.dp))
    Text("Operation", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = add, onClick = { add = true; calculated = false })
        ClickableLabel("Add") { add = true; calculated = false }
        Spacer(Modifier.width(18.dp))
        RadioButton(selected = !add, onClick = { add = false; calculated = false })
        ClickableLabel("Subtract") { add = false; calculated = false }
    }
    Spacer(Modifier.height(4.dp))
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = if (frequency == "Every few days") "Custom interval" else frequency,
            onValueChange = {},
            readOnly = true,
            label = { Text("Frequency") },
            trailingIcon = { Text("▾") },
            modifier = Modifier.fillMaxWidth()
                .semantics {
                    contentDescription = "Frequency dropdown"
                    stateDescription = if (frequency == "Every few days") "Custom interval" else frequency
                    role = Role.Button
                }
                .clickable { frequencyMenu = true }
        )
        Box(Modifier.matchParentSize().clickable { frequencyMenu = true })
        DropdownMenu(
            expanded = frequencyMenu,
            onDismissRequest = { frequencyMenu = false },
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
            border = androidx.compose.foundation.BorderStroke(
                0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        ) {
            Column(
                modifier = Modifier
                    .width(144.dp)
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                listOf(
                    "Daily" to "Daily",
                    "Weekly" to "Weekly",
                    "Monthly" to "Monthly",
                    "Custom interval" to "Every few days"
                ).forEach { (label, value) ->
                    DropdownMenuItem(
                        text = { Text(label, softWrap = true) },
                        onClick = { frequency = value; frequencyMenu = false; calculated = false },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
    if (frequency == "Every few days") {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = customDays,
            onValueChange = { customDays = it.filter(Char::isDigit).take(4); calculated = false },
            label = { Text("Repeat every (days)") },
            placeholder = { Text("e.g. 3") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
    }
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = startingValue,
        onValueChange = { startingValue = it.filter { c -> c.isDigit() || c == '.' || c == '-' }.let { v -> if (v.count { c -> c == '.' } <= 1 && v.drop(1).none { c -> c == '-' }) v else startingValue }; calculated = false },
        label = { Text("Starting value (optional)") },
        placeholder = { Text("Leave blank to start from zero") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
    val startingValueInvalid = startingValue.isNotBlank() && (startingValue.toDoubleOrNull()?.isFinite() != true)
    if (startingValueInvalid) {
        Spacer(Modifier.height(4.dp))
        ErrorText("Enter a valid starting value.")
    }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = unit,
        onValueChange = { unit = it.take(20); calculated = false },
        label = { Text("Unit (optional)") },
        placeholder = { Text("e.g. rupees, points, items") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    val startDate = start.toDate()
    val targetDate = target.toDate()
    val initial = startingValue.toDoubleOrNull() ?: if (startingValue.isBlank()) 0.0 else Double.NaN
    val change = amount.toDoubleOrNull()
    val intervalDays = when (frequency) { "Daily" -> 1L; "Weekly" -> 7L; "Monthly" -> 0L; else -> customDays.toLongOrNull() ?: 0L }
    val valid = startDate != null && targetDate != null && !targetDate.isBefore(startDate) && !startingValueInvalid && initial.isFinite() && change != null && change.isFinite() && change >= 0.0 && (frequency == "Monthly" || intervalDays > 0L)
    Spacer(Modifier.height(12.dp))
    Button(onClick = { calculated = true }, enabled = valid, modifier = Modifier.fillMaxWidth()) { Text("Calculate") }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = {
        start = DateInputState.from(LocalDate.now()); target = DateInputState.from(LocalDate.now())
        startingValue = ""; amount = ""; add = true; frequency = "Daily"; customDays = ""; unit = ""; calculated = false
    }, modifier = Modifier.fillMaxWidth()) { Text("Reset") }

    if (calculated) {
        if (!valid) {
            ErrorText("Check the dates and enter valid non-negative amounts.")
        } else {
            val occurrences = if (frequency == "Monthly") {
                // Monthly occurrences always use the original start date as the anchor
                // (for example, Jan 31 -> Feb 28 -> Mar 31). Count them directly
                // instead of looping potentially hundreds of thousands of times
                // during composition.
                val wholeMonths = ChronoUnit.MONTHS.between(startDate!!, targetDate!!)
                val baseCount = wholeMonths + 1L // includes the start date
                if (startDate.plusMonths(baseCount).isAfter(targetDate)) baseCount else baseCount + 1L
            } else {
                val days = ChronoUnit.DAYS.between(startDate!!, targetDate!!)
                days / intervalDays + 1L
            }
            val signedChange = if (add) change!! else -change!!
            val result = initial + signedChange * occurrences.toDouble()
            if (!result.isFinite() || occurrences >= 1_000_000L) {
                ErrorText("This date range or value is too large to calculate safely.")
            } else {
                val formatted = java.text.DecimalFormat("#,##0.########").format(result)
                val unitText = unit.trim()
                val valueText = if (unitText.isEmpty()) formatted else "$formatted $unitText"
                val action = if (add) "adding" else "subtracting"
                val amountText = java.text.DecimalFormat("#,##0.########").format(change!!)
                val unitLabel = if (unitText.isEmpty()) "units" else unitText
                val frequencyLabel = when (frequency) {
                    "Daily" -> "daily"
                    "Weekly" -> "weekly"
                    "Monthly" -> "monthly"
                    else -> "every $intervalDays days"
                }
                val startingLabel = if (initial != 0.0) "Starting from ${java.text.DecimalFormat("#,##0.########").format(initial)}, " else ""
                val detail = "${startingLabel}${action} $amountText $unitLabel $frequencyLabel for $occurrences ${if (occurrences == 1L) "occurrence" else "occurrences"}, from ${formatDate(startDate!!)} to ${formatDate(targetDate!!)}."
                val historyPayload = JSONObject()
                    .put("startDate", startDate.toString())
                    .put("targetDate", targetDate.toString())
                    .put("startingValue", startingValue)
                    .put("amount", amount)
                    .put("add", add)
                    .put("frequency", frequency)
                    .put("customDays", customDays)
                    .put("unit", unit)
                    .toString()
                LaunchedEffect(calculated) {
                    if (calculated && historyEntry == null && !isTrackerEditor) {
                        val id = HistoryStore.nextId(context)
                        HistoryStore.addCalculationUnlessAlreadyLatest(
                            context,
                            HistoryEntry(id, HistoryType.VALUE_TRACKER, id, valueText, detail, historyPayload)
                        )
                    }
                }
                ResultCard("Result", valueText, detail)
                ResultActions("Value Tracker result: $valueText\n$detail")
                if (historyEntry == null || isTrackerEditor) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        val saved = runCatching { JSONObject(historyEntry?.payload ?: "{}") }.getOrElse { JSONObject() }
                        val existingSavedTracker = historyEntry?.let { entry -> TrackerStore.load(context).firstOrNull { it.id == entry.id } }
                        trackerName = saved.optString("trackerName", existingSavedTracker?.name ?: "")
                        trackerTargetValue = if (saved.isNull("trackerTargetValue")) "" else saved.optString("trackerTargetValue", "")
                        showSaveTracker = true
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (historyEntry?.let { entry -> TrackerStore.load(context).any { it.id == entry.id } } == true) "Update Tracker" else "Save Tracker")
                    }
                    if (historyEntry?.let { entry -> TrackerStore.load(context).any { it.id == entry.id } } == true) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                adjustmentAmount = ""
                                adjustmentAdd = true
                                showAdjustValueDialog = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Adjust value") }
                        val savedTrackerForHistory = TrackerStore.load(context).firstOrNull { it.id == historyEntry.id }
                        val savedAdjustments = runCatching {
                            JSONObject(savedTrackerForHistory?.payload ?: "{}").optJSONArray("adjustments") ?: JSONArray()
                        }.getOrElse { JSONArray() }
                        if (savedAdjustments.length() > 0) {
                            TextButton(
                                onClick = { showAdjustmentHistoryDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Adjustment history (${savedAdjustments.length()})") }
                        }
                        TextButton(onClick = { showDeleteTrackerConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Delete Tracker", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (showDeleteTrackerConfirm) {
                    AlertDialog(
                        onDismissRequest = { showDeleteTrackerConfirm = false },
                        title = { Text("Delete tracker?") },
                        text = { Text("This tracker will be removed from Saved Trackers. This cannot be undone.") },
                        confirmButton = { TextButton(onClick = {
                            historyEntry?.let { TrackerStore.delete(context, it.id) }
                            showDeleteTrackerConfirm = false
                            onTrackerSaved()
                        }) { Text("Delete") } },
                        dismissButton = { TextButton(onClick = { showDeleteTrackerConfirm = false }) { Text("Cancel") } }
                    )
                }
                if (showAdjustValueDialog) {
                    val savedTracker = historyEntry?.let { entry -> TrackerStore.load(context).firstOrNull { it.id == entry.id } }
                    val snapshot = savedTracker?.let { calculateTrackerSnapshot(it.payload) }
                    val enteredAmount = adjustmentAmount.toDoubleOrNull()
                    AlertDialog(
                        onDismissRequest = { showAdjustValueDialog = false },
                        title = { Text("Adjust value") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Current value: ${snapshot?.formattedValue() ?: "—"}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Row(
                                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { adjustmentAdd = true },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(selected = adjustmentAdd, onClick = { adjustmentAdd = true })
                                        Text("Increase")
                                    }
                                    Row(
                                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { adjustmentAdd = false },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(selected = !adjustmentAdd, onClick = { adjustmentAdd = false })
                                        Text("Decrease")
                                    }
                                }
                                OutlinedTextField(
                                    value = adjustmentAmount,
                                    onValueChange = { value ->
                                        adjustmentAmount = value.filter { it.isDigit() || it == '.' }
                                            .let { filtered -> if (filtered.count { it == '.' } <= 1) filtered else adjustmentAmount }
                                    },
                                    label = { Text("Adjustment amount") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                                )
                                Text(
                                    "This correction will be saved separately and included in future tracker and widget values.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val tracker = savedTracker
                                    val currentSnapshot = snapshot
                                    val amountValue = enteredAmount
                                    if (tracker != null && currentSnapshot != null && amountValue != null &&
                                        amountValue.isFinite() && amountValue > 0.0
                                    ) {
                                        val delta = if (adjustmentAdd) amountValue else -amountValue
                                        val newValue = currentSnapshot.currentValue + delta
                                        if (newValue.isFinite()) {
                                            val payload = JSONObject(tracker.payload)
                                            val adjustments = payload.optJSONArray("adjustments") ?: JSONArray()
                                            adjustments.put(
                                                JSONObject()
                                                    .put("delta", delta)
                                                    .put("amount", amountValue)
                                                    .put("operation", if (adjustmentAdd) "increase" else "decrease")
                                                    .put("previousValue", currentSnapshot.currentValue)
                                                    .put("newValue", newValue)
                                                    .put("timestamp", System.currentTimeMillis())
                                            )
                                            payload.put("adjustments", adjustments)
                                            TrackerStore.save(
                                                context,
                                                tracker.copy(
                                                    summary = formatTrackerNumber(newValue) +
                                                        if (currentSnapshot.unit.isBlank()) "" else " ${currentSnapshot.unit}",
                                                    payload = payload.toString()
                                                )
                                            )
                                            showAdjustValueDialog = false
                                            adjustmentAmount = ""
                                            onTrackerSaved()
                                        }
                                    }
                                },
                                enabled = enteredAmount != null && enteredAmount.isFinite() && enteredAmount > 0.0
                            ) { Text("Save adjustment") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showAdjustValueDialog = false }) { Text("Cancel") }
                        }
                    )
                }
                if (showAdjustmentHistoryDialog) {
                    val savedTracker = historyEntry?.let { entry -> TrackerStore.load(context).firstOrNull { it.id == entry.id } }
                    val adjustments = runCatching {
                        JSONObject(savedTracker?.payload ?: "{}").optJSONArray("adjustments") ?: JSONArray()
                    }.getOrElse { JSONArray() }
                    AlertDialog(
                        onDismissRequest = { showAdjustmentHistoryDialog = false },
                        title = { Text("Adjustment history") },
                        text = {
                            Column(
                                Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                for (index in adjustments.length() - 1 downTo 0) {
                                    val item = adjustments.optJSONObject(index) ?: continue
                                    val delta = item.optDouble("delta", 0.0)
                                    val date = java.text.DateFormat.getDateTimeInstance(
                                        java.text.DateFormat.MEDIUM,
                                        java.text.DateFormat.SHORT
                                    ).format(java.util.Date(item.optLong("timestamp")))
                                    Text(
                                        "${if (delta >= 0) "+" else "−"}${formatTrackerNumber(kotlin.math.abs(delta))}${if (savedTracker?.let { calculateTrackerSnapshot(it.payload).unit }.orEmpty().isBlank()) "" else " ${calculateTrackerSnapshot(savedTracker!!.payload).unit}"}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        "${formatTrackerNumber(item.optDouble("previousValue", 0.0))} → ${formatTrackerNumber(item.optDouble("newValue", 0.0))}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (index > 0) HorizontalDivider()
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { showAdjustmentHistoryDialog = false }) { Text("Close") } }
                    )
                }
                if (showSaveTracker) {
                    AlertDialog(
                        onDismissRequest = { showSaveTracker = false },
                        title = { Text("Save Tracker") },
                        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = trackerName, onValueChange = { trackerName = it.take(60) }, label = { Text("Tracker name") }, placeholder = { Text("e.g. Savings") }, singleLine = true)
                            OutlinedTextField(value = trackerTargetValue, onValueChange = { v -> trackerTargetValue = v.filter { c -> c.isDigit() || c == '.' || c == '-' }.let { if (it.count { c -> c == '.' } <= 1 && it.drop(1).none { c -> c == '-' }) it else trackerTargetValue } }, label = { Text("Target value (optional)") }, placeholder = { Text("Enter your target") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = savedTrackerTargetDate != null, onCheckedChange = { enabled ->
                                    savedTrackerTargetDate = if (enabled) LocalDate.now() else null
                                })
                                ClickableLabel("Set target date (optional)") {
                                    savedTrackerTargetDate = if (savedTrackerTargetDate == null) LocalDate.now() else null
                                }
                            }
                            savedTrackerTargetDate?.let { selectedDate ->
                                DateSelector(
                                    "Saved tracker target date",
                                    DateInputState.from(selectedDate),
                                    { state -> savedTrackerTargetDate = state.toDate() },
                                    allowToday = true
                                )
                                if (start.toDate()?.let { selectedDate.isBefore(it) } == true) {
                                    ErrorText("Saved target date must be on or after the start date.")
                                }
                            }
                        } },
                        confirmButton = { TextButton(onClick = {
                            val name = trackerName.trim()
                            if (name.isNotEmpty()) {
                                val targetNumber = trackerTargetValue.toDoubleOrNull()
                                if (trackerTargetValue.isNotBlank() && (targetNumber == null || !targetNumber.isFinite())) return@TextButton
                                val previous = runCatching { JSONObject(historyEntry?.payload ?: "{}") }.getOrElse { JSONObject() }
                                val existingTrackerId = previous.optLong("trackerId", 0L).takeIf { it > 0L }
                                    ?: historyEntry?.id?.takeIf { entryId -> TrackerStore.load(context).any { it.id == entryId } }
                                val id = existingTrackerId ?: HistoryStore.nextId(context)
                                val savedPayload = JSONObject(historyPayload)
                                    .put("trackerName", name)
                                    .put("trackerId", id)
                                    .put("trackerTargetValue", targetNumber ?: JSONObject.NULL)
                                    .put("savedTrackerTargetDate", savedTrackerTargetDate?.toString() ?: JSONObject.NULL)
                                    .put("adjustments", previous.optJSONArray("adjustments") ?: JSONArray())
                                    .toString()
                                TrackerStore.save(context, SavedTracker(id, name, valueText, detail, savedPayload, id))
                                showSaveTracker = false
                                onTrackerSaved()
                            }
                        }, enabled = trackerName.isNotBlank() &&
                            (trackerTargetValue.isBlank() || trackerTargetValue.toDoubleOrNull()?.isFinite() == true) &&
                            (savedTrackerTargetDate == null || start.toDate()?.let { !savedTrackerTargetDate!!.isBefore(it) } == true)) { Text("Save") } },
                        dismissButton = { TextButton(onClick = { showSaveTracker = false }) { Text("Cancel") } }
                    )
                }
            }
        }
    }
}

@Composable
fun AddSubtractScreen(holidays: List<Holiday>, openSettings: () -> Unit, historyEntry: HistoryEntry? = null) {
    var start by rememberPersistentState("addSubtract.start", DateInputState.from(LocalDate.now()), ::encodeDateInput, ::decodeDateInput)
    var years by rememberPersistentState("addSubtract.years", "0", { it }, { it }); var months by rememberPersistentState("addSubtract.months", "0", { it }, { it })
    var weeks by rememberPersistentState("addSubtract.weeks", "0", { it }, { it }); var days by rememberPersistentState("addSubtract.days", "0", { it }, { it })
    var add by rememberPersistentState("addSubtract.add", true, { it.toString() }, { it.toBooleanStrictOrNull() ?: true }); var business by rememberPersistentState("addSubtract.business", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })
    var calculated by rememberPersistentState("addSubtract.calculated", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })

    Text("Add or Subtract from a Date", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Move a date forward or backward by years, months, weeks and days.", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(14.dp))
    DateSelector("Start Date", start, { start = it; calculated = false }, allowToday = true)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AmountField("Years", years, { years = it; calculated = false }, Modifier.weight(1f))
        AmountField("Months", months, { months = it; calculated = false }, Modifier.weight(1f))
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AmountField("Weeks", weeks, { weeks = it; calculated = false }, Modifier.weight(1f))
        AmountField("Days", days, { days = it; calculated = false }, Modifier.weight(1f))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(add, { add = true; calculated = false }); ClickableLabel("Add") { add = true; calculated = false }
        Spacer(Modifier.width(10.dp)); RadioButton(!add, { add = false; calculated = false }); ClickableLabel("Subtract") { add = false; calculated = false }
    }
    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(business, { business = it; calculated = false }); ClickableLabel("Apply weeks/days as business days") { business = !business; calculated = false } }
    TextButton(onClick = openSettings, modifier = Modifier.offset(x = (-10).dp), contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Holiday settings (${holidays.size})") }

    val date = start.toDate()
    val y = years.toLongOrNull() ?: 0L; val m = months.toLongOrNull() ?: 0L; val w = weeks.toLongOrNull() ?: 0L; val d = days.toLongOrNull() ?: 0L
    val inputsValid = date != null && listOf(y, m, w, d).all { it <= MAX_INPUT_AMOUNT }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(historyEntry?.id) {
        if (historyEntry?.type == HistoryType.ADD_SUBTRACT) {
            val o = JSONObject(historyEntry.payload)
            parseDatePayload(historyEntry.payload, "start")?.let { start = DateInputState.from(it) }
            years = o.optString("years", "0"); months = o.optString("months", "0"); weeks = o.optString("weeks", "0"); days = o.optString("days", "0")
            add = o.optBoolean("add", true); business = o.optBoolean("business", false); calculated = true
        }
    }
    LaunchedEffect(calculated) {
        if (calculated && historyEntry == null && inputsValid) {
            val sign = if (add) 1 else -1
            val initial = runCatching { date!!.plusYears(sign*y).plusMonths(sign*m) }.getOrNull()
            val delta = runCatching { Math.addExact(Math.multiplyExact(w, 7L), d) }.getOrNull()
            val result = if (initial != null && delta != null) runCatching { if (business) addBusinessDays(initial, sign*delta, holidays) else initial.plusDays(sign*delta) }.getOrNull() else null
            if (result != null) {
                val summary = formatDate(result)
                val details = "${formatDate(date)} ${if (add) "+" else "−"} ${y}y ${m}m ${w}w ${d}d\nResult: $summary"
                val payload = JSONObject().put("start", date.toString()).put("years", years).put("months", months).put("weeks", weeks).put("days", days).put("add", add).put("business", business).toString()
                val id = HistoryStore.nextId(context)
                HistoryStore.addCalculationUnlessAlreadyLatest(context, HistoryEntry(id, HistoryType.ADD_SUBTRACT, id, summary, details, payload))
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Button(onClick = { if (inputsValid) calculated = true }, enabled = inputsValid, modifier = Modifier.fillMaxWidth()) { Text("Calculate") }
    if (date != null && calculated) {
        val sign = if (add) 1 else -1
        val tooLarge = listOf(y, m, w, d).any { it > MAX_INPUT_AMOUNT }
        if (tooLarge) {
            ErrorText("Please use values up to $MAX_INPUT_AMOUNT for each field.")
        } else {
            val initialResult: LocalDate? = try {
                date.plusYears(sign * y).plusMonths(sign * m)
            } catch (_: DateTimeException) {
                null
            }
            if (initialResult != null) {
                val delta = try { Math.addExact(Math.multiplyExact(w, 7L), d) } catch (_: ArithmeticException) { Long.MAX_VALUE }
                val dayLimit = if (business) MAX_INPUT_AMOUNT else MAX_INPUT_AMOUNT * 7L
                if (delta > dayLimit) {
                    ErrorText("The requested number of days is too large.")
                } else {
                    val result: LocalDate? = try {
                        if (!business) initialResult.plusDays(sign * delta)
                        else addBusinessDays(initialResult, sign * delta, holidays)
                    } catch (_: DateTimeException) {
                        null
                    }
                    if (result != null) {
                        ResultCard("Result", formatDate(result), dayName(result))
                        ResultActions("Result: ${formatDate(result)}\n${dayName(result)}")
                    }
                    else ErrorText("The requested date is outside the supported date range.")
                }
            } else ErrorText("The requested date is outside the supported date range.")
        }
    }
    Spacer(Modifier.height(10.dp))
    OutlinedButton(onClick = { start = DateInputState.from(LocalDate.now()); years="0"; months="0"; weeks="0"; days="0"; add=true; business=false; calculated=false }, Modifier.fillMaxWidth()) { Text("Reset") }
}

@Composable
fun DayCounterScreen(holidays: List<Holiday>, openSettings: () -> Unit, historyEntry: HistoryEntry? = null) {
    var start by rememberPersistentState("counter.start", DateInputState.from(LocalDate.now()), ::encodeDateInput, ::decodeDateInput)
    var amount by rememberPersistentState("counter.amount", "0", { it }, { it })
    var add by rememberPersistentState("counter.add", true, { it.toString() }, { it.toBooleanStrictOrNull() ?: true })
    var business by rememberPersistentState("counter.business", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })
    var calculated by rememberPersistentState("counter.calculated", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })

    Text("Day Counter", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Count a number of calendar or business days from a date.", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(14.dp))
    DateSelector("Start Date", start, { start = it; calculated = false }, allowToday = true)
    Spacer(Modifier.height(8.dp))
    AmountField("Number of days", amount, { amount = it; calculated = false }, Modifier.fillMaxWidth())
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(add, { add = true; calculated = false }); ClickableLabel("Add") { add = true; calculated = false }
        Spacer(Modifier.width(10.dp)); RadioButton(!add, { add = false; calculated = false }); ClickableLabel("Subtract") { add = false; calculated = false }
    }
    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(business, { business = it; calculated = false }); ClickableLabel("Count business days only") { business = !business; calculated = false } }
    TextButton(onClick = openSettings, modifier = Modifier.offset(x = (-10).dp), contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Holiday settings (${holidays.size})") }

    val date = start.toDate(); val n = amount.toLongOrNull()
    val counterValid = date != null && n != null && n <= MAX_INPUT_AMOUNT
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(historyEntry?.id) {
        if (historyEntry?.type == HistoryType.COUNTER) {
            val o = JSONObject(historyEntry.payload)
            parseDatePayload(historyEntry.payload, "start")?.let { start = DateInputState.from(it) }
            amount = o.optString("amount", "0"); add = o.optBoolean("add", true); business = o.optBoolean("business", false); calculated = true
        }
    }
    LaunchedEffect(calculated) {
        if (calculated && historyEntry == null && date != null && n != null && n <= MAX_INPUT_AMOUNT) {
            val signed = if (add) n else -n
            val result = runCatching { if (business) addBusinessDays(date, signed, holidays) else date.plusDays(signed) }.getOrNull()
            if (result != null) {
                val summary = formatDate(result)
                val details = "${formatDate(date)} ${if (add) "+" else "−"} $n days\nResult: $summary"
                val payload = JSONObject().put("start", date.toString()).put("amount", amount).put("add", add).put("business", business).toString()
                val id = HistoryStore.nextId(context)
                HistoryStore.addCalculationUnlessAlreadyLatest(context, HistoryEntry(id, HistoryType.COUNTER, id, summary, details, payload))
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Button(onClick = { if (counterValid) calculated = true }, enabled = counterValid, modifier = Modifier.fillMaxWidth()) { Text("Calculate") }
    if (date != null && n != null && calculated) {
        if (n > MAX_INPUT_AMOUNT) {
            ErrorText("Please use a value up to $MAX_INPUT_AMOUNT days.")
        } else {
            val signed = if (add) n else -n
            val result = try { if (business) addBusinessDays(date, signed, holidays) else date.plusDays(signed) } catch (_: DateTimeException) { null }
            if (result != null) {
                ResultCard("Result", formatDate(result), dayName(result))
                ResultActions("Result: ${formatDate(result)}\n${dayName(result)}")
            }
            else ErrorText("The requested date is outside the supported date range.")
        }
    }
    Spacer(Modifier.height(10.dp))
    OutlinedButton(onClick = { start = DateInputState.from(LocalDate.now()); amount="0"; add=true; business=false; calculated=false }, Modifier.fillMaxWidth()) { Text("Reset") }
}

@Composable
fun DayOfWeekScreen(historyEntry: HistoryEntry? = null) {
    var date by rememberPersistentState("weekday.date", DateInputState.from(LocalDate.now()), ::encodeDateInput, ::decodeDateInput)
    var calculated by rememberPersistentState("weekday.calculated", false, { it.toString() }, { it.toBooleanStrictOrNull() ?: false })
    Text("Day of the Week", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Find the weekday for any date.", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(14.dp))
    DateSelector("Date", date, { date = it; calculated = false }, allowToday = true)
    Spacer(Modifier.height(8.dp))
    val validDate = date.toDate() != null
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(historyEntry?.id) {
        if (historyEntry?.type == HistoryType.WEEKDAY) {
            parseDatePayload(historyEntry.payload, "date")?.let { date = DateInputState.from(it) }
            calculated = true
        }
    }
    LaunchedEffect(calculated) {
        if (calculated && historyEntry == null && validDate) {
            val selectedDate = date.toDate()!!
            val summary = dayName(selectedDate)
            val details = "${formatDate(selectedDate)}\n$summary"
            val id = HistoryStore.nextId(context)
            HistoryStore.addCalculationUnlessAlreadyLatest(context, HistoryEntry(id, HistoryType.WEEKDAY, id, summary, details, datePayload(selectedDate).toString()))
        }
    }
    Button(onClick = { if (validDate) calculated = true }, enabled = validDate, modifier = Modifier.fillMaxWidth()) { Text("Calculate") }
    if (calculated) date.toDate()?.let { selectedDate ->
        ResultCard("Day", dayName(selectedDate), formatDate(selectedDate))
        InfoResultCard("Day of Year", selectedDate.dayOfYear.toString(), "of ${selectedDate.lengthOfYear()} days")
        val isoWeek = selectedDate.get(WeekFields.ISO.weekOfWeekBasedYear())
        val isoWeeksInYear = selectedDate.range(WeekFields.ISO.weekOfWeekBasedYear()).maximum
        InfoResultCard("Week of Year", isoWeek.toString(), "of $isoWeeksInYear weeks")
        val daysLeft = (selectedDate.lengthOfYear() - selectedDate.dayOfYear).toLong()
        InfoResultCard("Days Left in Year", daysLeft.toString(), if (daysLeft == 1L) "day remaining" else "days remaining")
        ResultActions(
            "Day: ${dayName(selectedDate)}\n${formatDate(selectedDate)}\n\nDay of Year: ${selectedDate.dayOfYear} of ${selectedDate.lengthOfYear()} days\n\nWeek of Year: $isoWeek of $isoWeeksInYear weeks\n\nDays Left in Year: $daysLeft ${if (daysLeft == 1L) "day remaining" else "days remaining"}"
        )
    }
}

internal fun formattedTime(value: LocalTime): String = value.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))

internal fun defaultReminderTime(now: LocalDateTime = LocalDateTime.now()): LocalTime {
    // The picker works in whole minutes. Start the Add Reminder form at the
    // next selectable minute so a new same-day reminder is immediately valid.
    return now.withSecond(0).withNano(0).plusMinutes(1).toLocalTime()
}

internal fun repeatHelpText(repeat: ReminderRepeat, interval: Int = 1): String? = if (interval > 1 && repeat != ReminderRepeat.NONE) {
    when (repeat) {
        ReminderRepeat.DAILY -> "Repeats every $interval days, starting from the chosen date."
        ReminderRepeat.WEEKLY -> "Repeats every $interval weeks on the same weekday, starting from the chosen date."
        ReminderRepeat.MONTHLY -> "Repeats every $interval months on the same day, starting from the chosen date. In shorter months it uses the last day."
        else -> "Repeats every $interval years on the same date, starting from the chosen date."
    }
} else when (repeat) {
    ReminderRepeat.NONE -> null
    ReminderRepeat.DAILY -> "Repeats every day at the chosen time, starting from the chosen date."
    ReminderRepeat.WEEKLY -> "Repeats every week on the same weekday as the chosen date."
    ReminderRepeat.MONTHLY -> "Repeats every month on the same day. In shorter months it uses the last day of the month."
    ReminderRepeat.YEARLY -> "Useful for birthdays and anniversaries. The year is kept as the original date; the reminder uses the next occurrence."
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DateReminderScreen(
    darkTheme: Boolean,
    initialReminderId: String? = null,
    onInitialReminderHandled: () -> Unit = {},
    startNewForm: Boolean = false,
    onNewFormHandled: () -> Unit = {},
    snackbarHost: SnackbarHostState? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? MainActivity
    val today = LocalDate.now()
    var reminders by remember { mutableStateOf(ReminderStore.load(context)) }
    // Reminders that were created from a to-do (they get a small "To-do reminder" tag in the list).
    val todoReminderIds = remember(reminders) { TodoStore.load(context).mapNotNull { it.reminderId }.toSet() }
    var yearProgressEnabled by remember { mutableStateOf(DateReminderWidget.isYearProgressEnabled(context)) }
    var title by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable(stateSaver = DateInputStateSaver) { mutableStateOf(DateInputState.from(today)) }
    var time by rememberSaveable(stateSaver = LocalTimeSaver) { mutableStateOf(defaultReminderTime()) }
    var repeatName by rememberSaveable { mutableStateOf(ReminderRepeat.NONE.name) }
    val repeat = ReminderRepeat.fromStored(repeatName)
    var customRepeat by rememberSaveable { mutableStateOf(false) }
    var intervalText by rememberSaveable { mutableStateOf("1") }
    val intervalValue: Int? = if (customRepeat && repeat != ReminderRepeat.NONE) intervalText.toIntOrNull()?.takeIf { it in 1..99 } else 1
    var showRepeatMenu by remember { mutableStateOf(false) }
    var showUnitMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var showForm by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var highlightedReminderId by rememberSaveable { mutableStateOf<String?>(null) }
    val initialReminderRequester = remember { BringIntoViewRequester() }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            kotlinx.coroutines.delay(60_000L)
        }
    }

    fun openAddForm() {
        title = ""
        val currentDate = LocalDate.now()
        val nextTime = defaultReminderTime()
        date = DateInputState.from(if (nextTime < LocalTime.now()) currentDate.plusDays(1) else currentDate)
        time = nextTime
        repeatName = ReminderRepeat.NONE.name
        customRepeat = false
        intervalText = "1"
        editingId = null
        showForm = true
    }

    fun openEditForm(reminder: DateReminder) {
        title = reminder.title
        date = DateInputState.from(reminder.date)
        time = reminder.time
        repeatName = reminder.repeat.name
        customRepeat = reminder.interval > 1
        intervalText = reminder.interval.toString()
        editingId = reminder.id
        showForm = true
    }

    LaunchedEffect(startNewForm) {
        if (startNewForm) {
            openAddForm()
            onNewFormHandled()
        }
    }

    LaunchedEffect(initialReminderId, reminders) {
        val targetId = initialReminderId ?: return@LaunchedEffect
        if (reminders.any { it.id == targetId }) {
            // Calendar reminder navigation opens the Date Reminder section, then brings
            // the exact tapped reminder into view and briefly highlights it.
            highlightedReminderId = targetId
            kotlinx.coroutines.delay(100L)
            initialReminderRequester.bringIntoView()
            kotlinx.coroutines.delay(1800L)
            if (highlightedReminderId == targetId) highlightedReminderId = null
        }
        onInitialReminderHandled()
    }

    fun totalDaysText(reminder: DateReminder): String {
        val target = reminderTarget(reminder, LocalDateTime.now())
        val totalDays = ReminderDateMath.totalDays(today, target.toLocalDate())
        return if (totalDays < 0) "Date passed" else "Total: $totalDays ${unit(totalDays, "day")}"
    }

    fun weekdayText(reminder: DateReminder): String =
        reminderTarget(reminder, LocalDateTime.now()).toLocalDate().dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())

    fun reminderValidationMessage(): String? {
        val currentDate = LocalDate.now()
        val selected = date.toDate() ?: return "Please enter a valid reminder date."
        if (intervalValue == null) return "Enter a repeat number from 1 to 99."
        // Repeating reminders may start on a past date; the next occurrence is used.
        if (repeat != ReminderRepeat.NONE) return null
        if (selected.isBefore(currentDate)) {
            return "Past dates can't be used for reminders. Please choose today or a future date."
        }
        if (selected.isEqual(currentDate) && !time.isAfter(LocalTime.now())) {
            return "This time has already passed today. Choose a later time or a future date."
        }
        return null
    }

    fun countdownText(reminder: DateReminder): String {
        val zone = ZoneId.systemDefault()
        val now = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone)
        val target = reminderTarget(reminder, now.toLocalDateTime()).atZone(zone)
        return ReminderDateMath.preciseCountdown(now, target)
    }

    Text("Date Reminder", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Save an important date and get a notification when it arrives.", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(14.dp))

    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Year Progress Reminder", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Shows the current year progress in the existing widget. No date or time is needed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = yearProgressEnabled,
                onCheckedChange = { enabled ->
                    yearProgressEnabled = enabled
                    DateReminderWidget.setYearProgressEnabled(context, enabled)
                }
            )
        }
    }
    Spacer(Modifier.height(12.dp))

    Button(onClick = { openAddForm() }, modifier = Modifier.fillMaxWidth()) { Text("Add Reminder") }
    Spacer(Modifier.height(12.dp))

    if (reminders.isEmpty()) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No reminders yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("Add a birthday, anniversary, expiry date or any important date.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    } else {
        Text("Saved reminders", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        reminders.forEach { reminder ->
            val isHighlighted = highlightedReminderId == reminder.id
            val highlightColor = if (reminder.repeats) {
                Color(0xFF7E57C2)
            } else {
                Color(0xFFFFA000)
            }
            val animatedHighlight = animateColorAsState(
                targetValue = if (isHighlighted) highlightColor.copy(alpha = 0.10f) else Color.Transparent,
                animationSpec = tween(durationMillis = 260),
                label = "reminderHighlight"
            )
            val animatedBorder = animateColorAsState(
                targetValue = if (isHighlighted) highlightColor.copy(alpha = 0.70f) else Color.Transparent,
                animationSpec = tween(durationMillis = 260),
                label = "reminderHighlightBorder"
            )
            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp)
                    .then(if (initialReminderId == reminder.id) Modifier.bringIntoViewRequester(initialReminderRequester) else Modifier),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isHighlighted) {
                        animatedHighlight.value.compositeOver(MaterialTheme.colorScheme.surfaceVariant)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                border = if (isHighlighted) {
                    androidx.compose.foundation.BorderStroke(1.2.dp, animatedBorder.value)
                } else null
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if (reminder.id in todoReminderIds) {
                            Text(
                                "To-do reminder",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(reminder.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        // The date line carries the weekday. "Next" is only shown when it differs from the saved date.
                        val nextDate = reminderTarget(reminder, LocalDateTime.now()).toLocalDate()
                        val weekday = weekdayText(reminder)
                        val showNext = reminder.repeats && nextDate != reminder.date
                        Text(
                            if (showNext) formatDate(reminder.date) else "${formatDate(reminder.date)} • $weekday",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "🔔 ${formattedTime(reminder.time)}" + if (reminder.repeats) " • ${reminder.repeatText}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (showNext) {
                            Text(
                                "Next: ${formatDate(nextDate)} • $weekday",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            countdownText(reminder),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!reminder.repeats) {
                            Text(
                                totalDaysText(reminder),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = { openEditForm(reminder) }) { Text("Edit") }
                        TextButton(onClick = {
                            val removed = reminder
                            ReminderScheduler.cancel(context, removed.id)
                            reminders = reminders.filterNot { it.id == removed.id }
                            ReminderStore.save(context, reminders)
                            DateReminderWidget.updateAll(context)
                            snackbarHost?.let { host ->
                                scope.launch {
                                    host.currentSnackbarData?.dismiss()
                                    val result = host.showSnackbar(
                                        message = "Reminder deleted",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Long
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        reminders = (reminders.filterNot { it.id == removed.id } + removed)
                                            .sortedWith(compareBy<DateReminder> { it.date }.thenBy { it.time })
                                        ReminderStore.save(context, reminders)
                                        ReminderScheduler.schedule(context, removed)
                                        DateReminderWidget.updateAll(context)
                                    }
                                }
                            }
                        }) { Text("Delete") }
                    }
                }
            }
        }
    }

    if (showForm) {
        AlertDialog(
            onDismissRequest = { showForm = false },
            title = { Text(if (editingId == null) "Add reminder" else "Edit reminder", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(60) },
                        label = { Text("Reminder name") },
                        placeholder = { Text("Birthday, expiry date, trip…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    DateSelector("Reminder date", date, { date = it }, allowToday = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { showTimePicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Reminder time: ${formattedTime(time)}")
                    }
                    Box(Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { showRepeatMenu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Repeat: " + when {
                                    repeat == ReminderRepeat.NONE -> ReminderRepeat.NONE.menuLabel
                                    customRepeat -> "Custom"
                                    else -> repeat.menuLabel
                                }
                            )
                        }
                        DropdownMenu(
                            expanded = showRepeatMenu,
                            onDismissRequest = { showRepeatMenu = false },
                            shape = RoundedCornerShape(14.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            tonalElevation = 0.dp,
                            shadowElevation = 4.dp,
                            border = androidx.compose.foundation.BorderStroke(
                                0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                        ) {
                            ReminderRepeat.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.menuLabel) },
                                    modifier = Modifier.height(40.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    onClick = {
                                        repeatName = option.name
                                        customRepeat = false
                                        intervalText = "1"
                                        showRepeatMenu = false
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Custom…") },
                                modifier = Modifier.height(40.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                onClick = {
                                    if (repeat == ReminderRepeat.NONE) repeatName = ReminderRepeat.DAILY.name
                                    customRepeat = true
                                    showRepeatMenu = false
                                }
                            )
                        }
                    }
                    if (customRepeat && repeat != ReminderRepeat.NONE) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = intervalText,
                                onValueChange = { value -> intervalText = value.filter { it.isDigit() }.take(2) },
                                label = { Text("Every") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                                modifier = Modifier.width(96.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.weight(1f)) {
                                OutlinedButton(onClick = { showUnitMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        when (repeat) {
                                            ReminderRepeat.DAILY -> "Days"
                                            ReminderRepeat.WEEKLY -> "Weeks"
                                            ReminderRepeat.MONTHLY -> "Months"
                                            else -> "Years"
                                        }
                                    )
                                }
                                DropdownMenu(
                                    expanded = showUnitMenu,
                                    onDismissRequest = { showUnitMenu = false },
                                    shape = RoundedCornerShape(14.dp),
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            tonalElevation = 0.dp,
                                            shadowElevation = 4.dp,
                                            border = androidx.compose.foundation.BorderStroke(
                                                0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                            )
                                ) {
                                    listOf(
                                        ReminderRepeat.DAILY to "Days",
                                        ReminderRepeat.WEEKLY to "Weeks",
                                        ReminderRepeat.MONTHLY to "Months",
                                        ReminderRepeat.YEARLY to "Years"
                                    ).forEach { (unit, label) ->
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            modifier = Modifier.height(40.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                            onClick = {
                                                repeatName = unit.name
                                                showUnitMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    repeatHelpText(repeat, intervalValue ?: 1)?.let { help ->
                        Text(
                            help,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    // One message at a time: a blocking warning first, otherwise a permission heads-up.
                    val validationMessage = reminderValidationMessage()
                    if (validationMessage != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "⚠ $validationMessage",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        val resumeTick = activity?.resumeTick ?: 0
                        val permissionIssue = remember(resumeTick) { reminderPermissionIssue(context) }
                        permissionIssue?.let { issue ->
                            Spacer(Modifier.height(8.dp))
                            ReminderPermissionNote(issue) { openReminderPermissionSettings(context, issue) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                    val selected = date.toDate()
                    // Revalidate at click time as well as disabling Save in the UI.
                    // The selected time can pass while the dialog remains open.
                    if (title.isNotBlank() && selected != null && reminderValidationMessage() == null) {
                        val oldId = editingId
                        if (oldId != null) ReminderScheduler.cancel(context, oldId)
                        val reminder = DateReminder(oldId ?: newReminderId(), title.trim(), selected, time, repeat, intervalValue ?: 1)
                        reminders = (reminders.filterNot { it.id == reminder.id } + reminder)
                            .sortedWith(compareBy<DateReminder> { it.date }.thenBy { it.time })
                        ReminderStore.save(context, reminders)
                        ReminderScheduler.schedule(context, reminder)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            val alarm = context.getSystemService(android.content.Context.ALARM_SERVICE) as android.app.AlarmManager
                            if (!alarm.canScheduleExactAlarms()) activity?.requestExactAlarmPermissionIfNeeded()
                        }
                        DateReminderWidget.updateAll(context)
                        activity?.requestNotificationPermissionIfNeeded()
                        title = ""
                        val currentDate = LocalDate.now()
                        val nextTime = defaultReminderTime()
                        date = DateInputState.from(if (nextTime < LocalTime.now()) currentDate.plusDays(1) else currentDate)
                        time = nextTime
                        repeatName = ReminderRepeat.NONE.name
                        customRepeat = false
                        intervalText = "1"
                        editingId = null
                        showForm = false
                    }
                },
                enabled = title.isNotBlank() && date.toDate() != null && reminderValidationMessage() == null
            ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showForm = false }) { Text("Cancel") } }
        )
    }

    if (showTimePicker) {
        val pickerTheme = if (darkTheme) R.style.Theme_DayCalculator_TimePicker_Dark else R.style.Theme_DayCalculator_TimePicker_Light
        val pickerContext = remember(darkTheme) { ContextThemeWrapper(context, pickerTheme) }
        DisposableEffect(showTimePicker, darkTheme) {
            val dialog = android.app.TimePickerDialog(
                pickerContext,
                { _, hour, minute ->
                    // Commit hour and minute together from the picker.
                    time = LocalTime.of(hour, minute)
                    showTimePicker = false
                },
                time.hour,
                time.minute,
                false
            )
            dialog.setOnDismissListener { showTimePicker = false }
            dialog.show()
            onDispose { dialog.setOnDismissListener(null); dialog.dismiss() }
        }
    }
}


@Composable
private fun CalendarScreen(
    month: LocalDate,
    selectedDate: LocalDate?,
    onMonthChanged: (LocalDate) -> Unit,
    onSelectedDateChanged: (LocalDate?) -> Unit,
    onOpenReminder: (String) -> Unit,
    onOpenHistory: (HistoryEntry?) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val today = LocalDate.now()
    val selected = selectedDate
    var history by remember { mutableStateOf(HistoryStore.load(context)) }
    var reminders by remember { mutableStateOf(ReminderStore.load(context)) }
    var showMonthYearPicker by rememberSaveable { mutableStateOf(false) }
    var pickerYear by rememberSaveable { mutableStateOf(today.year) }

    LaunchedEffect(Unit) {
        history = HistoryStore.load(context)
        reminders = ReminderStore.load(context)
    }

    val historyDates = history.flatMap { datesInHistoryEntry(it) }.toSet()
    val firstDay = month.dayOfWeek.value
    val days = month.lengthOfMonth()
    fun reminderOccursOn(date: LocalDate, reminder: DateReminder): Boolean =
        reminderOccursOnDate(date, reminder)
    val historyDotColor = Color(0xFF5B8DEF)
    val reminderDotColor = Color(0xFFD98B2B)
    val yearlyReminderDotColor = Color(0xFF8E63C7)

    fun moveMonth(delta: Long) {
        onMonthChanged(month.plusMonths(delta))
        // Month navigation must never auto-select the same day number in the new month.
        onSelectedDateChanged(null)
    }

    fun chooseMonthYear(year: Int, monthValue: Int) {
        onMonthChanged(LocalDate.of(year, monthValue, 1))
        onSelectedDateChanged(null)
        showMonthYearPicker = false
    }

    Text("Calendar", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Browse dates, reminders and calculation history.", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(12.dp))
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { moveMonth(-1) }) { GlyphIcon(GlyphKind.CHEVRON_LEFT) }
                Text(
                    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())),
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable {
                        pickerYear = month.year
                        showMonthYearPicker = true
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                IconButton(onClick = { moveMonth(1) }) { GlyphIcon(GlyphKind.CHEVRON_RIGHT) }
            }
            Row(Modifier.fillMaxWidth()) {
                listOf("M","T","W","T","F","S","S").forEach {
                    Text(it, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(4.dp))
            val totalCells = ((firstDay - 1 + days + 6) / 7) * 7
            for (weekStart in 0 until totalCells step 7) {
                Row(Modifier.fillMaxWidth()) {
                    for (cell in weekStart until weekStart + 7) {
                        val day = cell - (firstDay - 1) + 1
                        if (day !in 1..days) {
                            Spacer(Modifier.weight(1f).height(46.dp))
                        } else {
                            val date = month.withDayOfMonth(day)
                            val isSelected = date == selected
                            val isToday = date == today
                            val hasHistory = date in historyDates
                            val hasYearlyReminder = reminders.any { it.repeats && reminderOccursOn(date, it) }
                            val hasOneTimeReminder = reminders.any { !it.repeats && reminderOccursOn(date, it) }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .padding(2.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectedDateChanged(date) }
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            day.toString(),
                                            color = if (isSelected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal
                                        )
                                        Row(
                                            Modifier.align(Alignment.BottomCenter),
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            if (hasHistory) Box(Modifier.size(4.dp).clip(RoundedCornerShape(2.dp))) {
                                                Canvas(Modifier.fillMaxSize()) { drawCircle(historyDotColor) }
                                            }
                                            if (hasOneTimeReminder) Box(Modifier.size(4.dp).clip(RoundedCornerShape(2.dp))) {
                                                Canvas(Modifier.fillMaxSize()) { drawCircle(reminderDotColor) }
                                            }
                                            if (hasYearlyReminder) Box(Modifier.size(4.dp).clip(RoundedCornerShape(2.dp))) {
                                                Canvas(Modifier.fillMaxSize()) { drawCircle(yearlyReminderDotColor) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    onMonthChanged(today.withDayOfMonth(1))
                    onSelectedDateChanged(today)
                }) { Text("Today") }
            }
        }
    }

    if (showMonthYearPicker) {
        AlertDialog(
            onDismissRequest = { showMonthYearPicker = false },
            title = { Text("Select month & year") },
            text = {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { pickerYear-- }) { GlyphIcon(GlyphKind.CHEVRON_LEFT) }
                        Text(pickerYear.toString(), Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { pickerYear++ }) { GlyphIcon(GlyphKind.CHEVRON_RIGHT) }
                    }
                    Spacer(Modifier.height(6.dp))
                    for (row in 0 until 4) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (column in 0 until 3) {
                                val monthValue = row * 3 + column + 1
                                val isCurrent = pickerYear == month.year && monthValue == month.monthValue
                                TextButton(
                                    onClick = { chooseMonthYear(pickerYear, monthValue) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        monthNames[monthValue - 1].take(3),
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMonthYearPicker = false }) { Text("Cancel") } }
        )
    }

    val selectedDate = selected
    if (selectedDate != null) {
        val selectedHistory = history.filter { selectedDate in datesInHistoryEntry(it) }
        val selectedReminders = reminders.filter { reminderOccursOn(selectedDate, it) }
        val yearLength = selectedDate.lengthOfYear().toDouble()
        val yearProgress = (selectedDate.dayOfYear / yearLength * 100.0).coerceIn(0.0, 100.0)
        Spacer(Modifier.height(10.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp)) {
                Text(formatDate(selectedDate), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(dayName(selectedDate), color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                val week = selectedDate.get(WeekFields.ISO.weekOfWeekBasedYear())
                Text(
                    "Day ${selectedDate.dayOfYear} of ${selectedDate.lengthOfYear()} • Week $week",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "${selectedDate.lengthOfYear() - selectedDate.dayOfYear} days remaining",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Text("Reminders", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                if (selectedReminders.isEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("No reminders", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Spacer(Modifier.height(2.dp))
                    selectedReminders.forEach { reminder ->
                        TextButton(
                            onClick = { onOpenReminder(reminder.id) },
                            modifier = Modifier.fillMaxWidth().bleedHorizontally(8.dp),
                            contentPadding = PaddingValues(vertical = 5.dp, horizontal = 8.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "•",
                                    color = if (reminder.repeats) yearlyReminderDotColor else reminderDotColor,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(reminder.title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
                                    Text(
                                        if (reminder.repeats) "${reminder.repeatText} • ${reminder.time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))}" else reminder.time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Text("Calculation History", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                if (selectedHistory.isEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("No calculation history", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Spacer(Modifier.height(2.dp))
                    selectedHistory.take(3).forEach { entry ->
                        TextButton(
                            onClick = { onOpenHistory(entry) },
                            modifier = Modifier.fillMaxWidth().bleedHorizontally(8.dp),
                            contentPadding = PaddingValues(vertical = 5.dp, horizontal = 8.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("•", color = historyDotColor, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(entry.type.label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
                                    Text(entry.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (selectedHistory.size > 3) {
                        TextButton(
                            onClick = { onOpenHistory(null) },
                            modifier = Modifier.offset(x = (-10).dp),
                            contentPadding = PaddingValues(vertical = 3.dp, horizontal = 10.dp)
                        ) {
                            Text("View all history")
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Text("Year Progress", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text("${String.format(Locale.getDefault(), "%.1f", yearProgress)}% of the year completed", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${String.format(Locale.getDefault(), "%.1f", 100.0 - yearProgress)}% remaining",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun entryDate(entry: HistoryEntry): LocalDate =
    Instant.ofEpochMilli(entry.timestamp).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
private fun TrackerProgressRow(label: String, progress: Float) {
    val safeProgress = progress.coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${(safeProgress * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
    androidx.compose.material3.LinearProgressIndicator(
        progress = { safeProgress },
        modifier = Modifier.fillMaxWidth().height(6.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.outlineVariant,
        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
    )
}

/** Muted line under a Saved Tracker progress bar (remaining value or days left). */
@Composable
private fun TrackerFooter(text: String?) {
    if (text == null) return
    Text(
        text,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun TrackersScreen(onCreate: () -> Unit, onOpen: (SavedTracker) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var trackers by remember { mutableStateOf(TrackerStore.load(context)) }

    Text("Saved Trackers", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Track your progress over time.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(14.dp))
    Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
        Text("+")
        Spacer(Modifier.width(8.dp))
        Text("Create Tracker")
    }
    Spacer(Modifier.height(8.dp))
    if (trackers.isEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("↗", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text("No trackers yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Create a tracker to see your progress here. You can add it to a widget later.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    } else {
        trackers.forEach { tracker ->
            val snapshot = remember(tracker.id, tracker.payload, LocalDate.now()) { calculateTrackerSnapshot(tracker.payload) }
            Card(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onOpen(tracker) },
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Header: name on the left, the projected value (small label above the number) on the right.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tracker.name,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.widthIn(max = 220.dp), horizontalAlignment = Alignment.End) {
                            Text(
                                "Projected value",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Text(
                                snapshot.formattedValue(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // One muted line for the date range and the goal. The goal date is shown only here.
                    val dateFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())
                    val shortFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.getDefault())
                    val startDate = snapshot.startDate
                    val goalDate = snapshot.targetDate
                    val rangeText = when {
                        startDate != null && goalDate != null ->
                            if (startDate.year == goalDate.year) "${startDate.format(shortFormatter)} → ${goalDate.format(dateFormatter)}"
                            else "${startDate.format(dateFormatter)} → ${goalDate.format(dateFormatter)}"
                        startDate != null -> "Start: ${startDate.format(dateFormatter)}"
                        goalDate != null -> "Goal date: ${goalDate.format(dateFormatter)}"
                        else -> null
                    }
                    val goalText = snapshot.targetValue?.let { target ->
                        "Goal: ${formatTrackerNumber(target)}${if (snapshot.unit.isBlank()) "" else " ${snapshot.unit}"}"
                    }
                    val summary = listOfNotNull(rangeText, goalText).joinToString("  ·  ")

                    val valueProgress = snapshot.valueProgress
                    val timeProgress = snapshot.timeProgress
                    val valueFooter = snapshot.targetValue?.let { target ->
                        val remaining = kotlin.math.abs(target - snapshot.currentValue)
                        if (snapshot.valueTargetReached) "Value target reached"
                        else "${formatTrackerNumber(remaining)}${if (snapshot.unit.isBlank()) "" else " ${snapshot.unit}"} remaining"
                    }
                    val timeFooter = snapshot.targetDate?.let { target ->
                        val daysLeft = ChronoUnit.DAYS.between(LocalDate.now(), target)
                        when {
                            snapshot.dateTargetReached || daysLeft <= 0L -> "Goal date reached"
                            daysLeft == 1L -> "1 day left"
                            else -> "$daysLeft days left"
                        }
                    }
                    val hasProgress = valueProgress != null || timeProgress != null

                    if (hasProgress) {
                        if (summary.isNotBlank()) {
                            Text(
                                summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                    } else if (summary.isNotBlank()) {
                        Text(
                            summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Progress: both bars side by side, each with its own remaining figure underneath.
                    if (valueProgress != null && timeProgress != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                TrackerProgressRow("Value progress", valueProgress)
                                TrackerFooter(valueFooter)
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                TrackerProgressRow("Time progress", timeProgress)
                                TrackerFooter(timeFooter)
                            }
                        }
                    } else if (valueProgress != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            TrackerProgressRow("Value progress", valueProgress)
                            TrackerFooter(valueFooter)
                        }
                    } else if (timeProgress != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            TrackerProgressRow("Time progress", timeProgress)
                            TrackerFooter(timeFooter)
                        }
                    }
                    if (snapshot.startDate != null && snapshot.targetDate?.isBefore(snapshot.startDate) == true) {
                        Text(
                            "Invalid goal date: it is before the start date.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        "Tap to view or edit details",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        // Refresh after returning from tracker editing so changed values appear immediately.
        LaunchedEffect(Unit) { trackers = TrackerStore.load(context) }
    }
}

@Composable
private fun HistoryScreen(onReopen: (HistoryEntry) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var entries by remember { mutableStateOf(HistoryStore.load(context)) }
    var filter by rememberSaveable { mutableStateOf<HistoryType?>(null) }
    var selected by rememberSaveable(stateSaver = HistoryEntrySaver) { mutableStateOf<HistoryEntry?>(null) }
    val visible = entries.filter { filter == null || it.type == filter }
    val today = LocalDate.now()
    val todayEntries = visible.filter { entryDate(it) == today }
    val yesterdayEntries = visible.filter { entryDate(it) == today.minusDays(1) }
    val earlierEntries = visible.filter { entryDate(it) < today.minusDays(1) }
    Text("History", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Your recent date calculations are saved on this device.", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("All") })
        HistoryType.entries.forEach { type -> FilterChip(selected = filter == type, onClick = { filter = if (filter == type) null else type }, label = { Text(type.label) }) }
    }
    Spacer(Modifier.height(8.dp))
    if (entries.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { HistoryStore.clear(context); entries = emptyList() }) { Text("Clear all") }
    }
    if (visible.isEmpty()) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No calculation history", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("Your recent date calculations will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    } else {
        @Composable
        fun historySection(title: String, sectionEntries: List<HistoryEntry>) {
            if (sectionEntries.isEmpty()) return
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
            sectionEntries.forEach { entry ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).clickable { selected = entry }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.type.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(entry.summary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            Text(formatDate(entryDate(entry)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(entry.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                }
            }
        }
        historySection("Today", todayEntries)
        historySection("Yesterday", yesterdayEntries)
        historySection("Earlier", earlierEntries)
    }
    selected?.let { entry ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(entry.type.label) }, text = { Text(entry.details) }, confirmButton = { TextButton(onClick = { selected = null; onReopen(entry) }) { Text("Open") } }, dismissButton = { TextButton(onClick = { HistoryStore.delete(context, entry.id); entries = HistoryStore.load(context); selected = null }) { Text("Delete") } })
    }
}

@Composable
private fun AmountField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(value, { onValueChange(it.filter(Char::isDigit).take(7)) }, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = modifier)
}

@Composable
private fun ErrorText(text: String) { Text(text, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium) }

@Composable
private fun InfoResultCard(title: String, main: String, sub: String) {
    Card(Modifier.fillMaxWidth().padding(top = 9.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(2.dp))
                    Text(sub, style = MaterialTheme.typography.bodyMedium)
                }
                Text(main, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ResultActions(text: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.End
    ) {
        TextButton(onClick = { copyResult(context, text) }) { Text("Copy") }
        TextButton(onClick = { shareResult(context, text) }) { Text("Share") }
    }
}

private fun copyResult(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("DayCalcy result", text))
    android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
}

private fun shareResult(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share result"))
}

@Composable
fun ResultCard(title: String, main: String, sub: String) {
    Card(Modifier.fillMaxWidth().padding(top = 9.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Text(main, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(sub, style = MaterialTheme.typography.bodyMedium)
        }
    }
}


@Composable
private fun AboutDialog(darkTheme: Boolean, onDismiss: () -> Unit, onOpenChangelog: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Keep the About panel, but remove the dark scrim behind it. This also avoids
    // the same dimmed appearance while launching the Play Store Privacy Policy link.
    val dialogView = LocalView.current
    SideEffect {
        (dialogView.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
    }
    val currentYear = LocalDate.now().year
    val versionName = BuildConfig.VERSION_NAME
    val versionCode = BuildConfig.VERSION_CODE
    val releasesUrl = "https://github.com/Veevek1/DayCalcy"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.drawable.app_icon_about),
                    contentDescription = "DayCalcy icon",
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.height(8.dp))
                Text("DayCalcy", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(releasesUrl)))
                            } catch (_: Exception) { }
                        },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = if (darkTheme) Color.Black else Color.White
                        ) {
                            Image(
                                painter = painterResource(id = if (darkTheme) R.drawable.ic_github_white else R.drawable.ic_github_black),
                                contentDescription = "GitHub",
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("Star on GitHub", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                if (BuildConfig.GITHUB_DESCRIPTION.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(BuildConfig.GITHUB_DESCRIPTION, style = MaterialTheme.typography.bodySmall)
                }

                DistributionSupportSection()

                Spacer(Modifier.height(10.dp))
                Text(
                    "Version: $versionName ($versionCode)",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Text(
                    "© $currentYear Veevek",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )

                if (BuildConfig.PRIVACY_POLICY_URL.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.PRIVACY_POLICY_URL)))
                                } catch (_: Exception) { }
                            },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shadowElevation = 3.dp
                    ) {
                        Text(
                            "Privacy Policy",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }

                if (BuildConfig.SHOW_CHANGELOG) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onOpenChangelog),
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shadowElevation = 3.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_changelog),
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "Changelog",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Normal
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    )
}

@Composable
private fun ChangelogScreen() {
    val entries = listOf(
        "3.44.5" to listOf(
            "New" to listOf(
                "Long-press the app icon for New to-do and New reminder shortcuts.",
                "Backup: save your reminders, to-dos, saved trackers and history to a file, and restore them later by merging or replacing."
            ),
            "Improvements" to listOf(
                "Deleting a to-do or a reminder now shows Undo (to-dos no longer ask first).",
                "Widgets show Loading... while they start after an update, instead of a placeholder.",
                "Clearer wording in the year-end and New Year notifications."
            ),
            "Fixes" to listOf(
                "Tracker widgets no longer pick the wrong tracker after restoring a backup on a new phone.",
                "The year-end notification now shows the year that is ending (2026 on 31 Dec 2026), not the year before it."
            )
        ),
        "3.44.4" to listOf(
            "Fixes" to listOf(
                "The resizable widget can now be made bigger, because launchers like Kvaesitso stopped it from growing enough to show the full information."
            )
        ),
        "3.44.3" to listOf(
            "Improvements" to listOf(
                "Cleaner Saved Tracker and reminder cards.",
                "Value Tracker: Frequency now sits above Starting value.",
                "Roomier tap highlights, and arrows and icons that look the same on every phone.",
                "The To-do widget's empty message is now centered and follows the app's theme.",
                "System Default on a dark phone now uses Dark. AMOLED is used only if you pick it.",
                "Reminder forms now tell you when notifications or exact alarms are off."
            ),
            "Fixes" to listOf(
                "The To-do popup now follows your Light, Dark and AMOLED theme.",
                "Fixed the text cursor staying on screen when setting a reminder in the To-do popup.",
                "Fixed the “Reminder date” title being hard to read.",
                "Fixed the back button highlight sitting off-centre on some phones.",
                "Fixed the Year Progress widget caption using the wrong colour when the app and phone themes differ."
            )
        ),
        "3.44.2" to listOf(
            "New" to listOf(
                "One resizable widget for a reminder or a tracker. Stretch it from 2 to 4 cells wide. Your existing widgets keep working.",
                "The widget can now be made one row tall.",
                "Added widget previews."
            ),
            "Improvements" to listOf(
                "Smaller month and day pickers.",
                "Simplified the Saved Tracker widgets. The small widget shows the name, the value and one progress bar. The large widget adds a slim time bar with the end date."
            ),
            "Fixes" to listOf(
                "Fixed the reminder widget ring starting empty on a newly added widget."
            )
        ),
        "3.44.1" to listOf(
            "New" to listOf(
                "Added a To-do List. Add tasks, tick them off and set reminders for them.",
                "Added a To-do widget for your home screen that you can resize.",
                "Reminders can now repeat every day, week or month, or on your own schedule."
            )
        ),
        "3.44.0" to listOf(
            "New" to listOf(
                "Added Saved Trackers to save and manage your calculations.",
                "Added small and large home-screen widgets for Saved Trackers."
            ),
            "Improvements" to listOf(
                "Improved the appearance and layout of Reminder and Year Progress widgets.",
                "Improved date and countdown information display.",
                "And many more changes and improvements!"
            )
        ),
        "3.43.9" to listOf(
            "New" to listOf(
                "Added a separate Dark theme with charcoal and dark-gray surfaces alongside Light and AMOLED."
            ),
            "Improvements" to listOf(
                "Improved small-widget reminder titles by placing the first word on line one and the remaining title on line two, with truncation based on the widget text width.",
                "Updated the large Year Progress widget countdown to spell out “minutes” and place the minutes remaining on a second line.",
                "Added a small history icon beside Changelog in the About section.",
                "Updated Bitcoin support wording from “Donate” to “Support.”"
            )
        ),
        "3.43.8" to listOf(
            "Fixes" to listOf(
                "Integrated Value Tracker calculations with the existing History section and Calendar history system."
            )
        ),
        "3.43.7" to listOf(
            "New" to listOf(
                "Added Value Tracker to track how values change over time, with customizable intervals, optional starting values and units, and Copy/Share results."
            ),
            "Improvements" to listOf(
                "Improved Value Tracker layout, labels, date validation, frequency dropdown styling, and calculation performance for large date ranges.",
                "Improved scroll restoration across Home and individual sections. Returning from tools or detail screens preserves the previous scroll position, while newly opened sections start at the top.",
                "Moved Date Reminder to the end of the Home screen cards and replaced its number with a theme-adaptive icon."
            )
        ),
        "3.43.6" to listOf(
            "UI Improvements" to listOf(
                "Matched the home-screen overflow menu background to the main cards and added rounded corners.",
                "Matched Holiday dropdown surfaces to the app cards and refined borders for Light and Dark themes.",
                "Balanced month and day dropdown widths and gave both the same moderate, scrollable maximum height.",
                "Rounded the Holiday list container without changing its existing colours."
            )
        ),
        "3.43.5" to listOf(
            "Stability" to listOf(
                "Fixed the donation method card background in Light Mode.",
                "Adjusted home screen spacing around the offline privacy message.",
                "Addressed the missing app title in the F-Droid listing."
            )
        ),
        "3.43.4" to listOf(
            "Reminders" to listOf(
                "Fixed yearly reminder handling and improved reminder type labels.",
                "Improved reminder scheduling validation and notification cleanup."
            ),
            "Calculators" to listOf(
                "Saved calculator inputs and results locally so they can be restored when reopening a calculator.",
                "Fixed History clearing so the same calculation can be recorded again."
            ),
            "UI Improvements" to listOf(
                "Improved responsive layouts and About section alignment.",
                "Kept the overflow menu compact and aligned its touch feedback.",
                "Improved theme colors for borders and selected filters.",
                "Matched reminder cards to the app's flat card style and refined home screen spacing."
            )
        ),
        "3.43.3" to listOf(
            "UI" to listOf(
                "Improved the layout for small, normal, large, and extra-large display and font sizes.",
                "Fixed pressed card effects so they stay inside rounded corners.",
                "Updated the About dialog layout for different screen sizes.",
                "Made the GitHub card consistent between Light and Dark mode and renamed it to Star on GitHub.",
                "Kept Privacy Policy clickable without the underline."
            ),
            "Build" to listOf(
                "Improved release build reproducibility for distribution builds."
            )
        ),
        "3.43.2" to listOf(
            "Fixes" to listOf(
                "Calculator inputs and the open screen are now kept when you rotate the phone or switch apps.",
                "Reminder and widget settings are handled more reliably after restoring from a backup.",
                "Widget countdown refresh is lighter on battery.",
                "Cards in the About section are now easier to see in dark mode."
            ),
            "Icon" to listOf(
                "Added an adaptive app icon that matches your phone's icon shape and supports themed icons on Android 13 and newer.",
                "Reduced the app size by removing duplicate icon images."
            )
        ),
        "3.43.1" to listOf(
            "About" to listOf(
                "Removed the Telegram link from About.",
                "Added a compact \"Buy me a coffee\" support option to the direct-distribution build.",
                "Added PayPal and Google Pay / UPI support using DayCalcy's theme-adaptive UI.",
                "Updated the Play Store GitHub description to \"For more information, check GitHub.\"",
                "Kept the direct-distribution GitHub description as \"For updates, check GitHub.\""
            ),
            "Build" to listOf(
                "Enabled R8 code shrinking and optimization for release builds."
            ),
            "Distribution" to listOf(
                "Added separate Play Store and direct-distribution build flavors.",
                "The Play Store flavor excludes the external payment UI and payment actions."
            )
        ),
        "3.43.0" to listOf(
            "Theme & System Bars" to listOf(
                "Fixed status-bar icons to follow DayCalcy's selected Light, Dark, or System theme.",
                "Fixed navigation-bar icons to follow DayCalcy's selected Light, Dark, or System theme.",
                "Reworked Light/Dark theme switching to apply the selected system-bar style through AndroidX edge-to-edge handling, reducing the visible status-bar transition flash.",
                "Made the navigation bar transparent so the app background continues naturally behind it.",
                "Fixed the extra white/black area above the Android navigation bar in 3-button navigation mode.",
                "Fixed bottom content insets so the last Home screen card is not clipped by the navigation area."
            )
        ),
        "3.42.9" to listOf(
            "Duration Calculator" to listOf(
                "Added a new Duration Calculator as the 6th main calculator, with Date Reminder remaining as the 7th.",
                "Calculates elapsed time between two dates and times, including overnight and multi-day durations.",
                "Added optional break-time deduction with validation.",
                "Duration calculations are saved to History and can be reopened."
            ),
            "About" to listOf(
                "Removed the “Thank you for using DayCalcy!” message and refined the About dialog spacing and Changelog row."
            )
        ),
        "3.42.8" to listOf(
            "Calendar" to listOf(
                "Improved selected-date information with matching Reminders, Calculation History and Year Progress sections.",
                "Added separate reminder and history markers, including yearly reminder markers on the same month and day.",
                "Reminder and history items now open their existing screens without changing the calendar date selection behavior."
            ),
            "Navigation" to listOf(
                "Returning from a reminder or reopened calculation now returns to the screen it was opened from."
            )
        ),
        "3.42.7" to listOf(
            "New" to listOf(
                "Added Date Calculation History for recent calculations.",
                "Added a Calendar view with reminder and history markers.",
                "Renamed the app to DayCalcy."
            ),
            "Tools" to listOf(
                "Added compact Calendar and History cards to the home screen.",
                "Added theme-aware Calendar and History icons for Light and Dark mode."
            ),
            "Other" to listOf(
                "Updated the proprietary license to allow use and sharing of the official unmodified app.",
                "Kept DayCalcy completely offline."
            )
        ),
        "3.42.6" to listOf(
            "App Icon" to listOf(
                "Introduced the new Day Calculator calendar and clock icon.",
                "Updated the About section to use the same small app logo.",
                "Prepared the icon as a clean square source for launcher theming."
            ),
            "Reminders" to listOf(
                "Added Done and Snooze 10 min actions to reminder notifications.",
                "Snoozing keeps the saved reminder date unchanged and does not replace the next yearly occurrence."
            ),
            "Results" to listOf(
                "Added one Copy and Share action for each complete calculation result."
            ),
            "About" to listOf(
                "Refined the Changelog item with a small inline history icon and no arrow."
            ),
            "Stability" to listOf(
                "Continued date, reminder, widget and Year Progress checks."
            )
        ),
        "3.42.5" to listOf(
            "Reminder Notifications" to listOf(
                "Improved reminder notification information.",
                "Added clearer Today, Tomorrow, and In X days wording.",
                "Added human-readable dates and weekdays.",
                "Improved expanded notification content."
            ),
            "Smart Reminders" to listOf(
                "Clear reminder titles can receive a more relevant notification style.",
                "Unrecognized reminders keep the standard notification."
            ),
            "Year Progress" to listOf(
                "Added special year-end and New Year notifications.",
                "Added positive messages that vary by year."
            ),
            "Reminders" to listOf(
                "Deleting a reminder now also cancels its posted notification.",
                "Improved reminder scheduling and cancellation reliability."
            ),
            "About" to listOf(
                "Changed the About title to Day Calculator.",
                "Removed the Created by Vivek text.",
                "Added an in-app Changelog."
            )
        ),
        "3.42.4" to listOf(
            "Year Progress" to listOf(
                "Refined Year Progress widgets.",
                "Improved the 2×2 widget.",
                "Simplified the 4×2 widget."
            ),
            "Widgets" to listOf(
                "Fixed widget backgrounds to follow Day Calculator's selected Light/Dark theme."
            ),
            "Reminders" to listOf(
                "Improved alarm request ID handling to avoid collisions.",
                "Improved fallback handling when Exact Alarm access is unavailable.",
                "Cleaned up migration handling for older reminder alarms."
            ),
            "Other" to listOf(
                "Refreshed the About section with Telegram and GitHub links.",
                "GitHub link now opens the Day Calculator Releases page.",
                "Continued stability and correctness improvements."
            )
        )
    )

    // The parent content container already provides vertical scrolling.
    // Keeping this screen non-scrollable avoids nested vertical-scroll measurement
    // errors when the Changelog is opened from the About dialog.
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        entries.forEachIndexed { index, (version, sections) ->
            if (index > 0) Spacer(Modifier.height(22.dp))
            Text(version, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            sections.forEach { (section, bullets) ->
                Text(section, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                bullets.forEach { bullet ->
                    Text("• $bullet", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 3.dp))
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun HolidaySettingsDialog(holidays: List<Holiday>, onDismiss: () -> Unit, onSave: (List<Holiday>) -> Unit) {
    var working by remember { mutableStateOf(holidays) }
    var name by rememberSaveable { mutableStateOf("") }
    var month by rememberSaveable { mutableStateOf(1) }
    var day by rememberSaveable { mutableStateOf(1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Holiday settings", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Add dates to exclude from business-day counts. No holidays are assumed by default.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(name, { name = it }, label = { Text("Holiday name") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MonthMenu(month, {
                        month = it
                        val maxDay = if (it == 2) 29 else daysInMonth(2026, it)
                        day = minOf(day, maxDay)
                    }, Modifier.weight(1f))
                    DayMenu(day, { day = it }, if (month == 2) 29 else daysInMonth(2026, month), Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    if (name.isNotBlank()) { working = (working + Holiday(month, day, name.trim())).distinctBy { "${it.month}-${it.day}-${it.name}" }; name = "" }
                }, Modifier.fillMaxWidth()) { Text("Add holiday") }
                Spacer(Modifier.height(8.dp))
                Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))) {
                    working.forEachIndexed { index, h ->
                        ListItem(headlineContent = { Text("${monthNames[h.month - 1].take(3)} ${h.day} — ${h.name}") }, trailingContent = { TextButton(onClick = { working = working.filterIndexed { i, _ -> i != index } }) { Text("Remove") } })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(working) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable private fun MonthMenu(value: Int, onValue: (Int) -> Unit, modifier: Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(monthNames[value - 1].take(3))
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
            border = androidx.compose.foundation.BorderStroke(
                0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        ) {
            // Keep this as one bounded, scrollable column. A LazyColumn nested
            // inside DropdownMenu can be measured with an unbounded height and
            // crash when the menu is opened on some Compose versions.
            Column(
                modifier = Modifier
                    .width(144.dp)
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                monthNames.forEachIndexed { i, n ->
                    DropdownMenuItem(
                        text = { Text(n) },
                        onClick = {
                            onValue(i + 1)
                            open = false
                        },
                        modifier = Modifier.height(40.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    )
                }
            }
        }
    }
}

@Composable private fun DayMenu(value: Int, onValue: (Int) -> Unit, max: Int, modifier: Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, Modifier.fillMaxWidth()) { Text(value.toString()) }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
            border = androidx.compose.foundation.BorderStroke(
                0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        ) {
            Column(
                Modifier.width(112.dp).heightIn(max = 240.dp).verticalScroll(rememberScrollState())
            ) {
                (1..max).forEach { n ->
                    DropdownMenuItem(
                        text = { Text(n.toString()) },
                        onClick = {
                            onValue(n)
                            open = false
                        },
                        modifier = Modifier.height(40.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    )
                }
            }
        }
    }
}

private fun formatDate(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault()))
private fun dayName(date: LocalDate): String = date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())

private fun exactAgePeriod(dob: LocalDate, at: LocalDate): Period {
    // A Feb 29 birthday is observed on Feb 28 in non-leap years.
    // Therefore 29 Feb 2024 -> 28 Feb 2025 is exactly 1 year.
    if (dob.monthValue == 2 && dob.dayOfMonth == 29 &&
        at.dayOfMonth == 28 && at.monthValue == 2 && !java.time.Year.isLeap(at.year.toLong()) &&
        at.year > dob.year
    ) {
        return Period.ofYears(at.year - dob.year)
    }
    return Period.between(dob, at)
}

private fun unit(value: Long, singular: String): String = if (value == 1L) singular else "${singular}s"
private fun unit(value: Int, singular: String): String = if (value == 1) singular else "${singular}s"

private fun nextBirthday(dob: LocalDate, at: LocalDate): LocalDate {
    fun candidate(year: Int): LocalDate = if (dob.monthValue == 2 && dob.dayOfMonth == 29 && !java.time.Year.isLeap(year.toLong())) LocalDate.of(year, 2, 28) else dob.withYear(year)
    var next = candidate(at.year)
    if (next.isBefore(at)) next = candidate(at.year + 1)
    return next
}

private data class HolidayCounts(val totalHolidays: Long, val weekdayHolidays: Long)

private fun countHolidayDatesBetween(start: LocalDate, end: LocalDate, includeEnd: Boolean, holidays: List<Holiday>): HolidayCounts {
    if (holidays.isEmpty()) return HolidayCounts(0, 0)
    val last = if (includeEnd) end else end.minusDays(1)
    if (last.isBefore(start)) return HolidayCounts(0, 0)

    var total = 0L
    var weekdays = 0L
    val firstYear = start.year.toLong()
    val lastYear = last.year.toLong()

    for (h in holidays.distinctBy { it.month to it.day }) {
        if (firstYear == lastYear) {
            val d = safeHolidayDate(firstYear, h)
            if (d != null && !d.isBefore(start) && !d.isAfter(last)) {
                total++
                if (isWeekday(d)) weekdays++
            }
            continue
        }

        // Handle the boundary years exactly.
        val firstDate = safeHolidayDate(firstYear, h)
        if (firstDate != null && !firstDate.isBefore(start) && !firstDate.isAfter(last)) {
            total++
            if (isWeekday(firstDate)) weekdays++
        }
        val lastDate = safeHolidayDate(lastYear, h)
        if (lastDate != null && !lastDate.isBefore(start) && !lastDate.isAfter(last)) {
            total++
            if (isWeekday(lastDate)) weekdays++
        }

        // Count complete years using the Gregorian 400-year cycle. This is
        // important for Feb 29: it occurs only in leap years, not every year.
        val firstFull = firstYear + 1L
        val lastFull = lastYear - 1L
        if (firstFull <= lastFull) {
            val fullYears = lastFull - firstFull + 1L
            val cycles = fullYears / 400L
            val rem = fullYears % 400L
            val occurrences400 = holidayOccurrencesIn400Years(h.month, h.day)
            total += cycles * occurrences400
            weekdays += cycles * weekdayOccurrencesIn400Years(h.month, h.day)

            var y = firstFull + cycles * 400L
            repeat(rem.toInt()) {
                val d = safeHolidayDate(y, h)
                if (d != null) {
                    total++
                    if (isWeekday(d)) weekdays++
                }
                y++
            }
        }
    }
    return HolidayCounts(total, weekdays)
}

private fun isWeekday(date: LocalDate): Boolean =
    date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY

private fun holidayOccurrencesIn400Years(month: Int, day: Int): Long =
    if (month == 2 && day == 29) 97L else 400L

private fun safeHolidayDate(year: Long, holiday: Holiday): LocalDate? = try {
    if (year !in 1L..999_999_999L) null else LocalDate.of(year.toInt(), holiday.month, holiday.day)
} catch (_: DateTimeException) { null }

private fun weekdayOccurrencesIn400Years(month: Int, day: Int): Long {
    var count = 0L
    for (year in 1..400) {
        val d = safeHolidayDate(year.toLong(), Holiday(month, day, ""))
        if (d != null && d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY) count++
    }
    return count
}

private fun countWeekendDays(start: LocalDate, end: LocalDate, includeEnd: Boolean): Long {
    val last = if (includeEnd) end else end.minusDays(1)
    if (last.isBefore(start)) return 0L

    // Count complete weeks mathematically instead of iterating through every date.
    val totalDays = ChronoUnit.DAYS.between(start, last) + 1L
    val completeWeeks = totalDays / 7L
    val remainder = totalDays % 7L
    var weekends = completeWeeks * 2L

    var day = start.dayOfWeek.value
    repeat(remainder.toInt()) {
        if (day == DayOfWeek.SATURDAY.value || day == DayOfWeek.SUNDAY.value) weekends++
        day = if (day == 7) 1 else day + 1
    }
    return weekends
}

private fun isBusinessDay(date: LocalDate, holidays: List<Holiday>): Boolean =
    date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY && holidays.none { it.month == date.monthValue && it.day == date.dayOfMonth }

private const val MAX_INPUT_AMOUNT = 1_000_000L

private fun addBusinessDays(start: LocalDate, amount: Long, holidays: List<Holiday>): LocalDate {
    if (amount == 0L) return start
    require(kotlin.math.abs(amount) <= MAX_INPUT_AMOUNT)

    // Exact semantics: the start date is never counted. Move one calendar day
    // at a time in the requested direction and count only business days.
    // This correctly handles starts on weekends and custom holidays in both
    // addition and subtraction directions.
    val step = if (amount > 0L) 1L else -1L
    var remaining = kotlin.math.abs(amount)
    var date = start
    while (remaining > 0L) {
        date = date.plusDays(step)
        if (isBusinessDay(date, holidays)) remaining--
    }
    return date
}
