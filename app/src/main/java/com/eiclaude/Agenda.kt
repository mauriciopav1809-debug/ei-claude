package com.eiclaude

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Usa as agendas Google já sincronizadas no celular (sem login extra). */
object Agenda {
    private val tz = TimeZone.getTimeZone("America/Sao_Paulo")

    fun list(c: Context, startDate: String, days: Int): String {
        val start = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }.parse(startDate)!!.time
        val end = start + days.coerceIn(1, 31) * 86_400_000L
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, start); ContentUris.appendId(it, end)
        }.build()
        val proj = arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_DISPLAY_NAME)
        val fmt = SimpleDateFormat("EEE dd/MM HH:mm", Locale("pt", "BR")).apply { timeZone = tz }
        val day = SimpleDateFormat("EEE dd/MM", Locale("pt", "BR")).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val out = StringBuilder()
        c.contentResolver.query(uri, proj, null, null, CalendarContract.Instances.BEGIN)?.use { cur ->
            while (cur.moveToNext()) {
                val cal = cur.getString(3) ?: ""
                if (cal.contains("Feriados", true) || cal.contains("SITREP", true)) continue
                val allDay = cur.getInt(2) == 1
                val `when` = if (allDay) day.format(cur.getLong(1)) + " (dia inteiro)" else fmt.format(cur.getLong(1))
                out.append("$`when` - ${cur.getString(0)} [$cal]\n")
            }
        }
        return out.toString().ifBlank { "Nenhum compromisso nesse período." }
    }

    fun create(c: Context, title: String, start: String, minutes: Int, allDay: Boolean, calendar: String): String {
        val calId = findCalendar(c, calendar) ?: return "Agenda '$calendar' não encontrada no celular."
        val isDay = allDay || start.length <= 10
        val v = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calId)
            put(CalendarContract.Events.TITLE, title)
            if (isDay) {
                val utc = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                val s = utc.parse(start.take(10))!!.time
                put(CalendarContract.Events.DTSTART, s)
                put(CalendarContract.Events.DTEND, s + 86_400_000L)
                put(CalendarContract.Events.ALL_DAY, 1)
                put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
            } else {
                val s = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = tz }.parse(start)!!.time
                put(CalendarContract.Events.DTSTART, s)
                put(CalendarContract.Events.DTEND, s + minutes.coerceAtLeast(5) * 60_000L)
                put(CalendarContract.Events.EVENT_TIMEZONE, tz.id)
            }
        }
        c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) ?: return "Falha ao criar o evento."
        return "Criado em '$calendar'."
    }

    private fun findCalendar(c: Context, name: String): Long? {
        val proj = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.IS_PRIMARY, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
        var primary: Long? = null
        var match: Long? = null
        c.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, proj, null, null, null)?.use { cur ->
            while (cur.moveToNext()) {
                if (cur.getInt(3) < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) continue
                val n = cur.getString(1) ?: ""
                if (cur.getInt(2) == 1) primary = cur.getLong(0)
                if (n.equals(name, true) || n.contains(name, true)) match = cur.getLong(0)
            }
        }
        return if (name.equals("Principal", true)) primary ?: match else match ?: if (name.equals("Tarefas", true)) null else primary
    }
}
