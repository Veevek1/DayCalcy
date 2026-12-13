package com.daycalculator.dynamic.app

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

/** Home screen backup icon: a plain down arrow in a circle, drawn with the same weight as the three dots. */
internal val BackupIconVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "Backup",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).addPath(
        pathData = PathParser().parsePathString(
            "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0 " +
                "M12 7.5v8 M8.8 12.6l3.2 3.2 3.2-3.2"
        ).toNodes(),
        stroke = SolidColor(androidx.compose.ui.graphics.Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ).build()
}

/**
 * Save everything the user created to one JSON file they choose, and restore it later.
 * The file is written through the system file picker, so the app needs no storage permission
 * and nothing is sent anywhere.
 */
internal object DayCalcyBackup {
    private const val FORMAT_VERSION = 1

    // The on-device stores. These names match the ones the screens and widgets use.
    private const val TODO_PREFS = "daycalcy_todos"
    private const val TRACKER_PREFS = "daycalcy_saved_trackers"
    private const val HISTORY_PREFS = "day_calculator_history"
    private const val SETTINGS_PREFS = "day_calculator_settings"
    private const val YEAR_PROGRESS_PREFS = "date_reminder_settings"

    private fun storedArray(context: Context, prefs: String, key: String): JSONArray =
        runCatching {
            JSONArray(context.getSharedPreferences(prefs, Context.MODE_PRIVATE).getString(key, "[]") ?: "[]")
        }.getOrDefault(JSONArray())

    /**
     * Adds the items of [backup] that are not already in [current] (matched by [idKey]); what is
     * already on the phone always wins. Optionally sorts newest first and caps the length.
     */
    private fun mergeArrays(
        current: JSONArray,
        backup: JSONArray,
        idKey: String,
        newestFirstBy: String? = null,
        limit: Int = Int.MAX_VALUE
    ): JSONArray {
        val seen = HashSet<String>()
        val items = ArrayList<JSONObject>()
        for (source in listOf(current, backup)) {
            for (i in 0 until source.length()) {
                val o = source.optJSONObject(i) ?: continue
                if (seen.add(o.optString(idKey).ifBlank { o.toString() })) items.add(o)
            }
        }
        val ordered = if (newestFirstBy != null) items.sortedByDescending { it.optLong(newestFirstBy) } else items
        return JSONArray().apply { ordered.take(limit).forEach { put(it) } }
    }

    fun create(context: Context): String {
        val root = JSONObject()
        root.put("app", "DayCalcy")
        root.put("format", FORMAT_VERSION)
        root.put("appVersion", BuildConfig.VERSION_NAME)
        root.put("createdAt", System.currentTimeMillis())

        val reminders = JSONArray()
        ReminderStore.load(context).forEach { r ->
            reminders.put(
                JSONObject()
                    .put("id", r.id)
                    .put("title", r.title)
                    .put("date", r.date.toString())
                    .put("time", r.time.toString())
                    .put("repeat", r.repeat.toStored())
                    .put("interval", r.interval)
            )
        }
        root.put("reminders", reminders)
        root.put("todos", storedArray(context, TODO_PREFS, "items"))
        root.put(
            "todosManualOrder",
            context.getSharedPreferences(TODO_PREFS, Context.MODE_PRIVATE).getBoolean("manual_order", false)
        )
        root.put("trackers", storedArray(context, TRACKER_PREFS, "items"))
        root.put("history", storedArray(context, HISTORY_PREFS, "entries"))

        val settings = context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
        root.put(
            "settings",
            JSONObject()
                .put("themeMode", settings.getString("theme_mode", "SYSTEM") ?: "SYSTEM")
                .put("lastDarkTheme", settings.getString("last_manual_dark_theme", "DARK") ?: "DARK")
                .put("customHolidays", settings.getString("custom_holidays", "") ?: "")
                .put(
                    "yearProgress",
                    context.getSharedPreferences(YEAR_PROGRESS_PREFS, Context.MODE_PRIVATE)
                        .getBoolean("year_progress_enabled", false)
                )
        )
        return root.toString(2)
    }

    /**
     * Restores a backup. With [merge] the file is added to what is on the phone and nothing there is
     * removed; without it the phone's data is replaced by the file. Returns null on success, or a
     * short message that says what is wrong.
     */
    fun restore(context: Context, text: String, merge: Boolean): RestoreOutcome {
        val root = runCatching { JSONObject(text) }.getOrNull()
        if (root == null || root.optString("app") != "DayCalcy" || root.optInt("format", 0) < 1) {
            return RestoreOutcome(error = "This is not a DayCalcy backup file.")
        }
        if (root.optInt("format", 0) > FORMAT_VERSION) {
            return RestoreOutcome(error = "This backup was made by a newer version of DayCalcy. Update the app and try again.")
        }

        val remindersJson = root.optJSONArray("reminders")
        val reminders: List<DateReminder>? = remindersJson?.let { array ->
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val title = o.optString("title")
                    if (id.isBlank() || title.isBlank()) continue
                    val date = runCatching { LocalDate.parse(o.optString("date")) }.getOrNull() ?: continue
                    val time = runCatching { LocalTime.parse(o.optString("time")) }.getOrNull() ?: LocalTime.of(9, 0)
                    add(
                        DateReminder(
                            id,
                            title,
                            date,
                            time,
                            ReminderRepeat.fromStored(o.optString("repeat")),
                            o.optInt("interval", 1).coerceIn(1, 99)
                        )
                    )
                }
            }
        }
        val todos = root.optJSONArray("todos")
        val trackers = root.optJSONArray("trackers")
        val history = root.optJSONArray("history")
        val settings = root.optJSONObject("settings")
        if (reminders == null && todos == null && trackers == null && history == null && settings == null) {
            return RestoreOutcome(error = "This backup file is empty.")
        }

        // How many of each kind were restored (replace) or newly added (merge), for the final message.
        var reminderCount = 0
        var todoCount = 0
        var trackerCount = 0
        var historyCount = 0

        return runCatching {
            if (reminders != null) {
                if (merge) {
                    val current = ReminderStore.load(context)
                    val known = current.map { it.id }.toSet()
                    val fresh = reminders.filter { it.id !in known }
                    reminderCount = fresh.size
                    ReminderStore.save(context, current + fresh)
                } else {
                    reminderCount = reminders.size
                    // Remove the alarms of what is on the phone now, then store the restored list.
                    ReminderStore.load(context).forEach { ReminderScheduler.cancel(context, it.id) }
                    ReminderStore.save(context, reminders)
                }
            }
            if (todos != null) {
                val prefs = context.getSharedPreferences(TODO_PREFS, Context.MODE_PRIVATE)
                if (merge) {
                    val current = storedArray(context, TODO_PREFS, "items")
                    val manual = if (current.length() == 0) {
                        root.optBoolean("todosManualOrder", true)
                    } else {
                        prefs.getBoolean("manual_order", false)
                    }
                    val merged = mergeArrays(current, todos, "id")
                    todoCount = merged.length() - current.length()
                    prefs.edit()
                        .putString("items", merged.toString())
                        .putBoolean("manual_order", manual)
                        .commit()
                } else {
                    todoCount = todos.length()
                    prefs.edit()
                        .putString("items", todos.toString())
                        .putBoolean("manual_order", root.optBoolean("todosManualOrder", true))
                        .commit()
                }
            }
            if (trackers != null) {
                val currentTrackers = storedArray(context, TRACKER_PREFS, "items")
                val value = if (merge) {
                    mergeArrays(currentTrackers, trackers, "id", newestFirstBy = "createdAt")
                } else {
                    trackers
                }
                trackerCount = if (merge) value.length() - currentTrackers.length() else trackers.length()
                context.getSharedPreferences(TRACKER_PREFS, Context.MODE_PRIVATE).edit()
                    .putString("items", value.toString())
                    .commit()
            }
            if (history != null) {
                val currentHistory = storedArray(context, HISTORY_PREFS, "entries")
                val value = if (merge) {
                    mergeArrays(currentHistory, history, "id", newestFirstBy = "timestamp", limit = 100)
                } else {
                    history
                }
                historyCount = if (merge) (value.length() - currentHistory.length()).coerceAtLeast(0) else history.length()
                context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE).edit()
                    .putString("entries", value.toString())
                    .commit()
            }
            // Theme, holidays and Year Progress are only replaced on a full restore. A merge keeps
            // the settings you have now.
            if (settings != null && !merge) {
                val editor = context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE).edit()
                settings.optString("themeMode").takeIf { it in setOf("SYSTEM", "LIGHT", "DARK", "AMOLED") }
                    ?.let { editor.putString("theme_mode", it) }
                settings.optString("lastDarkTheme").takeIf { it == "DARK" || it == "AMOLED" }
                    ?.let { editor.putString("last_manual_dark_theme", it) }
                if (settings.has("customHolidays")) {
                    editor.putString("custom_holidays", settings.optString("customHolidays"))
                }
                editor.commit()
                if (settings.has("yearProgress")) {
                    DateReminderWidget.setYearProgressEnabled(context, settings.optBoolean("yearProgress"))
                }
            }

            // Rebuild alarms, notifications and widgets from the restored data.
            ReminderScheduler.createChannel(context)
            ReminderScheduler.rescheduleAll(context)
            ReminderScheduler.scheduleYearProgressNotifications(context)
            DateReminderWidget.updateAll(context)
            TrackerWidgetProvider.updateAll(context)
            TodoWidget.updateAll(context)

            val parts = buildList {
                if (reminderCount > 0) add(countText(reminderCount, "reminder", "reminders"))
                if (todoCount > 0) add(countText(todoCount, "to-do", "to-dos"))
                if (trackerCount > 0) add(countText(trackerCount, "saved tracker", "saved trackers"))
                if (historyCount > 0) add(countText(historyCount, "history item", "history items"))
            }
            val summary = when {
                merge && parts.isEmpty() -> "Nothing new to add. Everything in the file is already here."
                merge -> "Merged: added ${joinParts(parts)}."
                parts.isEmpty() -> "Backup restored."
                else -> "Backup restored: ${joinParts(parts)}."
            }
            RestoreOutcome(summary = summary)
        }.getOrElse { RestoreOutcome(error = "Could not restore this backup.") }
    }

    private fun countText(n: Int, one: String, many: String): String = "$n ${if (n == 1) one else many}"

    private fun joinParts(parts: List<String>): String =
        if (parts.size <= 1) parts.joinToString() else parts.dropLast(1).joinToString(", ") + " and " + parts.last()

    // The app reloads itself after a restore, so the final message waits here until it is back.
    private const val NOTICE_PREFS = "daycalcy_backup_notice"

    fun setPendingNotice(context: Context, text: String?) {
        if (text != null) {
            context.getSharedPreferences(NOTICE_PREFS, Context.MODE_PRIVATE).edit().putString("message", text).commit()
        }
    }

    /** Returns the message left by the last restore (once), or null. */
    fun takePendingNotice(context: Context): String? {
        val prefs = context.getSharedPreferences(NOTICE_PREFS, Context.MODE_PRIVATE)
        val text = prefs.getString("message", null) ?: return null
        prefs.edit().remove("message").commit()
        return text
    }
}

/** Result of a restore: [error] explains a failure, otherwise [summary] says what was done. */
internal class RestoreOutcome(val error: String? = null, val summary: String? = null)

@Composable
internal fun BackupDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            message = runCatching {
                val written = context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(DayCalcyBackup.create(context).toByteArray(Charsets.UTF_8))
                    true
                } ?: false
                if (written) "Backup saved." else "Could not save the backup."
            }.getOrElse { "Could not save the backup." }
        }
    }
    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull()
            if (text.isNullOrBlank()) message = "Could not read that file." else pendingRestore = text
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Backup", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "Save your reminders, to-dos, saved trackers and history to a file you choose, " +
                        "or restore them from one. Nothing leaves your phone unless you move the file yourself.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = {
                        message = null
                        saveLauncher.launch("DayCalcy-backup-${LocalDate.now()}.json")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save backup to file") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        message = null
                        openLauncher.launch(arrayOf("*/*"))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Restore from file") }
                message?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )

    pendingRestore?.let { text ->
        fun runRestore(merge: Boolean) {
            val outcome = DayCalcyBackup.restore(context, text, merge)
            pendingRestore = null
            if (outcome.error != null) {
                message = outcome.error
            } else {
                DayCalcyBackup.setPendingNotice(context, outcome.summary)
                // Close the Backup dialog first, otherwise it would come back after the reload.
                onDismiss()
                (context as? Activity)?.recreate()
            }
        }
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore this backup?") },
            text = {
                Column {
                    Text(
                        "Merge adds the file to what is on this phone. Replace swaps everything for the file, so anything newer is lost.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = { runRestore(true) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("Merge") }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { runRestore(false) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("Replace") }
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = { pendingRestore = null },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Cancel") }
                }
            },
            confirmButton = {}
        )
    }
}
