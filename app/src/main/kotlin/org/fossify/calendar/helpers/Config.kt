package org.fossify.calendar.helpers

import android.content.Context
import android.media.AudioManager
import android.media.RingtoneManager
import org.fossify.calendar.R
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.scheduleCalDAVSync
import org.fossify.commons.extensions.getDefaultAlarmTitle
import org.fossify.commons.helpers.BaseConfig
import org.fossify.commons.helpers.DAY_MINUTES
import org.fossify.commons.helpers.YEAR_SECONDS

class Config(context: Context) : BaseConfig(context) {
    companion object {
        private const val ACENTO_SEMBRADO = "acento_sembrado"
        private const val ACENTO_V2_SEMBRADO = "acento_v2_sembrado"
        private const val ACENTO_V3_SEMBRADO = "acento_v3_sembrado"
        private const val SUSCRIPCIONES_JSON = "suscripciones_json"
        private const val SUSCRIPCIONES_AVISOS_APLICADOS = "suscripciones_avisos_aplicados"
        private const val SUSCRIPCIONES_AVISOS_MANUAL = "suscripciones_avisos_manual"
        private const val SUSCRIPCIONES_AVISOS_APLICADOS_V2 = "suscripciones_avisos_aplicados_v2"
        const val ACENTO_VINO = 0xFFB03A46.toInt()
        fun newInstance(context: Context) = Config(context)
    }

    var acentoSembrado: Boolean
        get() = prefs.getBoolean(ACENTO_SEMBRADO, false)
        set(acentoSembrado) = prefs.edit().putBoolean(ACENTO_SEMBRADO, acentoSembrado).apply()

    // Marca aparte para la siembra nueva (accentColor + sin tema dinamico): las instalaciones
    // que ya tenian acentoSembrado=true no se quedan con el acento viejo.
    var acentoV2Sembrado: Boolean
        get() = prefs.getBoolean(ACENTO_V2_SEMBRADO, false)
        set(v) = prefs.edit().putBoolean(ACENTO_V2_SEMBRADO, v).apply()

    // v3: vuelve a seguir el tema del telefono, solo fija el acento.
    var acentoV3Sembrado: Boolean
        get() = prefs.getBoolean(ACENTO_V3_SEMBRADO, false)
        set(v) = prefs.edit().putBoolean(ACENTO_V3_SEMBRADO, v).apply()

    // Suscripciones a calendarios de fuera, en JSON: id del calendario, nombre, direccion y estado.
    var suscripcionesJson: String
        get() = prefs.getString(SUSCRIPCIONES_JSON, "") ?: ""
        set(v) = prefs.edit().putString(SUSCRIPCIONES_JSON, v).apply()

    // Avisos que el puso a mano en eventos de una suscripcion, por identificador del evento.
    var suscripcionesAvisosManual: String
        get() = prefs.getString(SUSCRIPCIONES_AVISOS_MANUAL, "") ?: ""
        set(v) = prefs.edit().putString(SUSCRIPCIONES_AVISOS_MANUAL, v).apply()

    // Segunda pasada: los eventos que ya estaban se rehacen otra vez para que reciban el aviso
    // por defecto cuando el .ics no trae ninguno.
    var suscripcionesAvisosAplicadosV2: Boolean
        get() = prefs.getBoolean(SUSCRIPCIONES_AVISOS_APLICADOS_V2, false)
        set(v) = prefs.edit().putBoolean(SUSCRIPCIONES_AVISOS_APLICADOS_V2, v).apply()

    // Una sola vez por instalacion: rehacer los eventos viejos para que lleven el aviso del .ics.
    var suscripcionesAvisosAplicados: Boolean
        get() = prefs.getBoolean(SUSCRIPCIONES_AVISOS_APLICADOS, false)
        set(v) = prefs.edit().putBoolean(SUSCRIPCIONES_AVISOS_APLICADOS, v).apply()

    var showWeekNumbers: Boolean
        get() = prefs.getBoolean(WEEK_NUMBERS, false)
        set(showWeekNumbers) = prefs.edit().putBoolean(WEEK_NUMBERS, showWeekNumbers).apply()

    var startWeeklyAt: Int
        get() = prefs.getInt(START_WEEKLY_AT, 7)
        set(startWeeklyAt) = prefs.edit().putInt(START_WEEKLY_AT, startWeeklyAt).apply()

    var startWeekWithCurrentDay: Boolean
        get() = prefs.getBoolean(START_WEEK_WITH_CURRENT_DAY, false)
        set(startWeekWithCurrentDay) = prefs.edit()
            .putBoolean(START_WEEK_WITH_CURRENT_DAY, startWeekWithCurrentDay).apply()

    var showMidnightSpanningEventsAtTop: Boolean
        get() = prefs.getBoolean(SHOW_MIDNIGHT_SPANNING_EVENTS_AT_TOP, true)
        set(midnightSpanning) = prefs.edit()
            .putBoolean(SHOW_MIDNIGHT_SPANNING_EVENTS_AT_TOP, midnightSpanning).apply()

    var allowCustomizeDayCount: Boolean
        get() = prefs.getBoolean(ALLOW_CUSTOMIZE_DAY_COUNT, true)
        set(allow) = prefs.edit().putBoolean(ALLOW_CUSTOMIZE_DAY_COUNT, allow).apply()

    var vibrateOnReminder: Boolean
        get() = prefs.getBoolean(VIBRATE, false)
        set(vibrate) = prefs.edit().putBoolean(VIBRATE, vibrate).apply()

    @Deprecated("Not used on Oreo+ devices")
    var reminderSoundUri: String
        get() = prefs.getString(
            REMINDER_SOUND_URI,
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION).toString()
        )!!
        set(reminderSoundUri) = prefs.edit().putString(REMINDER_SOUND_URI, reminderSoundUri).apply()

    @Deprecated("Not used on Oreo+ devices")
    var reminderSoundTitle: String
        get() = prefs.getString(
            REMINDER_SOUND_TITLE,
            context.getDefaultAlarmTitle(RingtoneManager.TYPE_NOTIFICATION)
        )!!
        set(reminderSoundTitle) = prefs.edit().putString(REMINDER_SOUND_TITLE, reminderSoundTitle)
            .apply()

    @Deprecated("Not used on Oreo+ devices")
    var lastSoundUri: String
        get() = prefs.getString(LAST_SOUND_URI, "")!!
        set(lastSoundUri) = prefs.edit().putString(LAST_SOUND_URI, lastSoundUri).apply()

    var lastReminderChannel: Long
        get() = prefs.getLong(LAST_REMINDER_CHANNEL_ID, 0L)
        set(lastReminderChannel) = prefs.edit()
            .putLong(LAST_REMINDER_CHANNEL_ID, lastReminderChannel).apply()

    var storedView: Int
        get() = prefs.getInt(VIEW, MONTHLY_VIEW)
        set(view) = prefs.edit().putInt(VIEW, view).apply()

    var lastEventReminderMinutes1: Int
        get() = prefs.getInt(LAST_EVENT_REMINDER_MINUTES, 10)
        set(lastEventReminderMinutes) = prefs.edit()
            .putInt(LAST_EVENT_REMINDER_MINUTES, lastEventReminderMinutes).apply()

    var lastEventReminderMinutes2: Int
        get() = prefs.getInt(LAST_EVENT_REMINDER_MINUTES_2, REMINDER_OFF)
        set(lastEventReminderMinutes2) = prefs.edit()
            .putInt(LAST_EVENT_REMINDER_MINUTES_2, lastEventReminderMinutes2).apply()

    var lastEventReminderMinutes3: Int
        get() = prefs.getInt(LAST_EVENT_REMINDER_MINUTES_3, REMINDER_OFF)
        set(lastEventReminderMinutes3) = prefs.edit()
            .putInt(LAST_EVENT_REMINDER_MINUTES_3, lastEventReminderMinutes3).apply()

    var displayPastEvents: Int
        get() = prefs.getInt(DISPLAY_PAST_EVENTS, DAY_MINUTES)
        set(displayPastEvents) = prefs.edit().putInt(DISPLAY_PAST_EVENTS, displayPastEvents).apply()

    var displayCalendars: Set<String>
        get() = prefs.getStringSet(DISPLAY_CALENDARS, HashSet())!!
        set(displayCalendars) = prefs.edit().remove(DISPLAY_CALENDARS)
            .putStringSet(DISPLAY_CALENDARS, displayCalendars).apply()

    var quickFilterCalendars: Set<String>
        get() = prefs.getStringSet(QUICK_FILTER_CALENDARS, HashSet())!!
        set(quickFilterCalendars) = prefs.edit().remove(QUICK_FILTER_CALENDARS)
            .putStringSet(QUICK_FILTER_CALENDARS, quickFilterCalendars).apply()

    fun addQuickFilterCalendar(type: String) {
        val currQuickFilterCalendars = HashSet(quickFilterCalendars)
        currQuickFilterCalendars.add(type)
        quickFilterCalendars = currQuickFilterCalendars
    }

    val holidayPaths: Set<String>
        get() = prefs.getStringSet(HOLIDAY_PATHS, emptySet())!!.toSet()

    val holidayReminders: ArrayList<Int>
        get() = prefs.getString(HOLIDAY_REMINDERS, REMINDER_DEFAULT_VALUE)!!
            .split(",").map { it.toInt() }.toCollection(ArrayList())

    val holidayDataVersion: String
        get() = prefs.getString(HOLIDAY_DATA_VERSION, "")!!

    val hasPendingHolidayUpdate: Boolean
        get() = prefs.contains(HOLIDAY_PATHS) && holidayDataVersion.isEmpty()

    var showHolidayManagementNotice: Boolean
        get() = prefs.getBoolean(HOLIDAY_MANAGEMENT_NOTICE, false)
        set(show) = prefs.edit().putBoolean(HOLIDAY_MANAGEMENT_NOTICE, show).apply()

    fun initializeHolidayManagementNotice(versionCode: Int) {
        if (!prefs.contains(HOLIDAY_MANAGEMENT_NOTICE)) {
            showHolidayManagementNotice = lastVersion in 1..<versionCode
        }
    }

    fun saveHolidaySelection(paths: Set<String>, reminders: List<Int>, version: String): Boolean =
        prefs.edit()
            .putStringSet(HOLIDAY_PATHS, paths)
            .putString(HOLIDAY_REMINDERS, reminders.joinToString(","))
            .putString(HOLIDAY_DATA_VERSION, version)
            .commit()

    var listWidgetViewToOpen: Int
        get() = prefs.getInt(LIST_WIDGET_VIEW_TO_OPEN, DAILY_VIEW)
        set(viewToOpenFromListWidget) = prefs.edit()
            .putInt(LIST_WIDGET_VIEW_TO_OPEN, viewToOpenFromListWidget).apply()

    var caldavSync: Boolean
        get() = prefs.getBoolean(CALDAV_SYNC, false)
        set(caldavSync) {
            context.scheduleCalDAVSync(caldavSync)
            prefs.edit().putBoolean(CALDAV_SYNC, caldavSync).apply()
        }

    var caldavSyncedCalendarIds: String
        get() = prefs.getString(CALDAV_SYNCED_CALENDAR_IDS, "")!!
        set(calendarIDs) = prefs.edit().putString(CALDAV_SYNCED_CALENDAR_IDS, calendarIDs).apply()

    var lastUsedCaldavCalendarId: Int
        get() = prefs.getInt(
            LAST_USED_CALDAV_CALENDAR,
            getSyncedCalendarIdsAsList().firstOrNull() ?: STORED_LOCALLY_ONLY
        )
        set(calendarId) = prefs.edit().putInt(LAST_USED_CALDAV_CALENDAR, calendarId).apply()

    var paletteV2Applied: Boolean
        get() = prefs.getBoolean(PALETTE_V2_APPLIED, false)
        set(paletteV2Applied) = prefs.edit().putBoolean(PALETTE_V2_APPLIED, paletteV2Applied).apply()

    // Una sola vez: Festivos queda marcado aunque la instalacion ya existiera.
    var festivosMarcado: Boolean
        get() = prefs.getBoolean(FESTIVOS_MARCADO, false)
        set(festivosMarcado) = prefs.edit().putBoolean(FESTIVOS_MARCADO, festivosMarcado).apply()

    // Una sola vez: se pasa el aviso al canal nuevo del tono y se borran los viejos.
    var canalTonoV3Listo: Boolean
        get() = prefs.getBoolean(CANAL_TONO_V3, false)
        set(v) = prefs.edit().putBoolean(CANAL_TONO_V3, v).apply()

    var batteryAsked: Boolean
        get() = prefs.getBoolean(BATTERY_ASKED, false)
        set(batteryAsked) = prefs.edit().putBoolean(BATTERY_ASKED, batteryAsked).apply()

    var dayIconCode: Int
        get() = prefs.getInt(DAY_ICON_CODE, 0)
        set(dayIconCode) = prefs.edit().putInt(DAY_ICON_CODE, dayIconCode).apply()

    var syncLastTS: Long
        get() = prefs.getLong(SYNC_LAST_TS, 0L)
        set(syncLastTS) = prefs.edit().putLong(SYNC_LAST_TS, syncLastTS).apply()

    // Version de la app en la ultima bajada. Si cambia, la siguiente bajada es completa desde cero.
    var syncLastVersion: Int
        get() = prefs.getInt(SYNC_LAST_VERSION, 0)
        set(syncLastVersion) = prefs.edit().putInt(SYNC_LAST_VERSION, syncLastVersion).apply()

    var syncPendingDeletes: String
        get() = prefs.getString(SYNC_PENDING_DELETES, "") ?: ""
        set(syncPendingDeletes) = prefs.edit().putString(SYNC_PENDING_DELETES, syncPendingDeletes).apply()

    var lastUsedLocalCalendarId: Long
        get() = prefs.getLong(LAST_USED_LOCAL_CALENDAR_ID, LOCAL_CALENDAR_ID)
        set(lastUsedLocalCalendarId) = prefs.edit()
            .putLong(LAST_USED_LOCAL_CALENDAR_ID, lastUsedLocalCalendarId).apply()

    var lastUsedIgnoreCalendarsState: Boolean
        get() = prefs.getBoolean(LAST_USED_IGNORE_CALENDARS_STATE, false)
        set(lastUsedIgnoreCalendarsState) = prefs.edit()
            .putBoolean(LAST_USED_IGNORE_CALENDARS_STATE, lastUsedIgnoreCalendarsState).apply()

    var reminderAudioStream: Int
        get() = prefs.getInt(REMINDER_AUDIO_STREAM, AudioManager.STREAM_NOTIFICATION)
        set(reminderAudioStream) = prefs.edit().putInt(REMINDER_AUDIO_STREAM, reminderAudioStream)
            .apply()

    var replaceDescription: Boolean
        get() = prefs.getBoolean(REPLACE_DESCRIPTION, false)
        set(replaceDescription) = prefs.edit().putBoolean(REPLACE_DESCRIPTION, replaceDescription)
            .apply()

    var displayDescription: Boolean
        get() = prefs.getBoolean(DISPLAY_DESCRIPTION, true)
        set(displayDescription) = prefs.edit().putBoolean(DISPLAY_DESCRIPTION, displayDescription)
            .apply()

    var showGrid: Boolean
        get() = prefs.getBoolean(SHOW_GRID, false)
        set(showGrid) = prefs.edit().putBoolean(SHOW_GRID, showGrid).apply()

    var loopReminders: Boolean
        get() = prefs.getBoolean(LOOP_REMINDERS, false)
        set(loopReminders) = prefs.edit().putBoolean(LOOP_REMINDERS, loopReminders).apply()

    var dimPastEvents: Boolean
        get() = prefs.getBoolean(DIM_PAST_EVENTS, true)
        set(dimPastEvents) = prefs.edit().putBoolean(DIM_PAST_EVENTS, dimPastEvents).apply()

    var dimCompletedTasks: Boolean
        get() = prefs.getBoolean(DIM_COMPLETED_TASKS, true)
        set(dimCompletedTasks) = prefs.edit().putBoolean(DIM_COMPLETED_TASKS, dimCompletedTasks)
            .apply()

    fun getSyncedCalendarIdsAsList() =
        caldavSyncedCalendarIds.split(",").filter { it.trim().isNotEmpty() }
            .map { Integer.parseInt(it) }.toMutableList() as ArrayList<Int>

    fun getDisplayCalendarsAsList(): ArrayList<Long> {
        val visibles = displayCalendars
        if (visibles.isEmpty()) {
            return context.calendarsDB.getCalendars().mapNotNull { it.id }.toMutableList() as ArrayList<Long>
        }
        return visibles.map { it.toLong() }.toMutableList() as ArrayList<Long>
    }

    fun addDisplayCalendar(type: String) {
        addDisplayCalendars(HashSet(listOf(type)))
    }

    private fun addDisplayCalendars(types: Set<String>) {
        val currDisplayCalendars = HashSet(displayCalendars)
        currDisplayCalendars.addAll(types)
        displayCalendars = currDisplayCalendars
    }

    fun removeDisplayCalendars(types: Set<String>) {
        val currDisplayCalendars = HashSet(displayCalendars)
        currDisplayCalendars.removeAll(types)
        displayCalendars = currDisplayCalendars
    }

    var usePreviousEventReminders: Boolean
        get() = prefs.getBoolean(USE_PREVIOUS_EVENT_REMINDERS, true)
        set(usePreviousEventReminders) = prefs.edit()
            .putBoolean(USE_PREVIOUS_EVENT_REMINDERS, usePreviousEventReminders).apply()

    var defaultReminder1: Int
        get() = prefs.getInt(DEFAULT_REMINDER_1, 15)
        set(defaultReminder1) = prefs.edit().putInt(DEFAULT_REMINDER_1, defaultReminder1).apply()

    var defaultReminder2: Int
        get() = prefs.getInt(DEFAULT_REMINDER_2, REMINDER_OFF)
        set(defaultReminder2) = prefs.edit().putInt(DEFAULT_REMINDER_2, defaultReminder2).apply()

    var defaultReminder3: Int
        get() = prefs.getInt(DEFAULT_REMINDER_3, REMINDER_OFF)
        set(defaultReminder3) = prefs.edit().putInt(DEFAULT_REMINDER_3, defaultReminder3).apply()

    var pullToRefresh: Boolean
        get() = prefs.getBoolean(PULL_TO_REFRESH, false)
        set(pullToRefresh) = prefs.edit().putBoolean(PULL_TO_REFRESH, pullToRefresh).apply()

    var lastVibrateOnReminder: Boolean
        get() = prefs.getBoolean(LAST_VIBRATE_ON_REMINDER, context.config.vibrateOnReminder)
        set(lastVibrateOnReminder) = prefs.edit()
            .putBoolean(LAST_VIBRATE_ON_REMINDER, lastVibrateOnReminder).apply()

    var defaultStartTime: Int
        get() = prefs.getInt(DEFAULT_START_TIME, DEFAULT_START_TIME_NEXT_FULL_HOUR)
        set(defaultStartTime) = prefs.edit().putInt(DEFAULT_START_TIME, defaultStartTime).apply()

    var defaultDuration: Int
        // Una hora por defecto: con 0 el evento nacia con la misma hora de inicio y fin.
        get() = prefs.getInt(DEFAULT_DURATION, 60)
        set(defaultDuration) = prefs.edit().putInt(DEFAULT_DURATION, defaultDuration).apply()

    var defaultCalendarId: Long
        get() = prefs.getLong(DEFAULT_CALENDAR_ID, -1L)
        set(defaultCalendarId) = prefs.edit().putLong(DEFAULT_CALENDAR_ID, defaultCalendarId)
            .apply()

    var allowChangingTimeZones: Boolean
        get() = prefs.getBoolean(ALLOW_CHANGING_TIME_ZONES, false)
        set(allowChangingTimeZones) = prefs.edit()
            .putBoolean(ALLOW_CHANGING_TIME_ZONES, allowChangingTimeZones).apply()

    var addBirthdaysAutomatically: Boolean
        get() = prefs.getBoolean(ADD_BIRTHDAYS_AUTOMATICALLY, false)
        set(addBirthdaysAutomatically) = prefs.edit()
            .putBoolean(ADD_BIRTHDAYS_AUTOMATICALLY, addBirthdaysAutomatically).apply()

    var addAnniversariesAutomatically: Boolean
        get() = prefs.getBoolean(ADD_ANNIVERSARIES_AUTOMATICALLY, false)
        set(addAnniversariesAutomatically) = prefs.edit()
            .putBoolean(ADD_ANNIVERSARIES_AUTOMATICALLY, addAnniversariesAutomatically).apply()

    var birthdayReminders: ArrayList<Int>
        get() = prefs.getString(BIRTHDAY_REMINDERS, REMINDER_DEFAULT_VALUE)!!.split(",")
            .map { it.toInt() }.toMutableList() as ArrayList<Int>
        set(birthdayReminders) = prefs.edit()
            .putString(BIRTHDAY_REMINDERS, birthdayReminders.joinToString(",")).apply()

    var anniversaryReminders: ArrayList<Int>
        get() = prefs.getString(ANNIVERSARY_REMINDERS, REMINDER_DEFAULT_VALUE)!!.split(",")
            .map { it.toInt() }.toMutableList() as ArrayList<Int>
        set(anniversaryReminders) = prefs.edit()
            .putString(ANNIVERSARY_REMINDERS, anniversaryReminders.joinToString(",")).apply()

    var exportEvents: Boolean
        get() = prefs.getBoolean(EXPORT_EVENTS, true)
        set(exportEvents) = prefs.edit().putBoolean(EXPORT_EVENTS, exportEvents).apply()

    var exportTasks: Boolean
        get() = prefs.getBoolean(EXPORT_TASKS, true)
        set(exportTasks) = prefs.edit().putBoolean(EXPORT_TASKS, exportTasks).apply()

    var exportPastEntries: Boolean
        get() = prefs.getBoolean(EXPORT_PAST_EVENTS, true)
        set(exportPastEvents) = prefs.edit().putBoolean(EXPORT_PAST_EVENTS, exportPastEvents)
            .apply()

    var weeklyViewItemHeightMultiplier: Float
        get() = prefs.getFloat(WEEKLY_VIEW_ITEM_HEIGHT_MULTIPLIER, 1f)
        set(weeklyViewItemHeightMultiplier) = prefs.edit()
            .putFloat(WEEKLY_VIEW_ITEM_HEIGHT_MULTIPLIER, weeklyViewItemHeightMultiplier).apply()

    var weeklyViewDays: Int
        get() = prefs.getInt(WEEKLY_VIEW_DAYS, 7)
        set(weeklyViewDays) = prefs.edit().putInt(WEEKLY_VIEW_DAYS, weeklyViewDays).apply()

    var highlightWeekends: Boolean
        get() = prefs.getBoolean(HIGHLIGHT_WEEKENDS, false)
        set(highlightWeekends) = prefs.edit().putBoolean(HIGHLIGHT_WEEKENDS, highlightWeekends)
            .apply()

    var highlightWeekendsColor: Int
        get() = prefs.getInt(HIGHLIGHT_WEEKENDS_COLOR, context.resources.getColor(R.color.red_text))
        set(highlightWeekendsColor) = prefs.edit()
            .putInt(HIGHLIGHT_WEEKENDS_COLOR, highlightWeekendsColor).apply()

    var lastUsedEventSpan: Int
        get() = prefs.getInt(LAST_USED_EVENT_SPAN, YEAR_SECONDS)
        set(lastUsedEventSpan) = prefs.edit().putInt(LAST_USED_EVENT_SPAN, lastUsedEventSpan)
            .apply()

    var allowCreatingTasks: Boolean
        get() = prefs.getBoolean(ALLOW_CREATING_TASKS, false)
        set(allowCreatingTasks) = prefs.edit().putBoolean(ALLOW_CREATING_TASKS, allowCreatingTasks)
            .apply()

    var wasFilteredOutWarningShown: Boolean
        get() = prefs.getBoolean(WAS_FILTERED_OUT_WARNING_SHOWN, false)
        set(wasFilteredOutWarningShown) = prefs.edit()
            .putBoolean(WAS_FILTERED_OUT_WARNING_SHOWN, wasFilteredOutWarningShown).apply()

    var autoBackupCalendars: Set<String>
        get() = prefs.getStringSet(AUTO_BACKUP_CALENDARS, HashSet())!!
        set(autoBackupCalendars) = prefs.edit().remove(AUTO_BACKUP_CALENDARS)
            .putStringSet(AUTO_BACKUP_CALENDARS, autoBackupCalendars).apply()

    var autoBackupEvents: Boolean
        get() = prefs.getBoolean(AUTO_BACKUP_EVENTS, true)
        set(autoBackupEvents) = prefs.edit().putBoolean(AUTO_BACKUP_EVENTS, autoBackupEvents)
            .apply()

    var autoBackupTasks: Boolean
        get() = prefs.getBoolean(AUTO_BACKUP_TASKS, true)
        set(autoBackupTasks) = prefs.edit().putBoolean(AUTO_BACKUP_TASKS, autoBackupTasks).apply()

    var autoBackupPastEntries: Boolean
        get() = prefs.getBoolean(AUTO_BACKUP_PAST_ENTRIES, true)
        set(autoBackupPastEntries) = prefs.edit()
            .putBoolean(AUTO_BACKUP_PAST_ENTRIES, autoBackupPastEntries).apply()

    var lastUsedShowListWidgetHeader: Boolean
        get() = prefs.getBoolean(LAST_USED_SHOW_LIST_WIDGET_HEADER, true)
        set(lastUsedShowListWidgetHeader) = prefs.edit()
            .putBoolean(LAST_USED_SHOW_LIST_WIDGET_HEADER, lastUsedShowListWidgetHeader).apply()
}
