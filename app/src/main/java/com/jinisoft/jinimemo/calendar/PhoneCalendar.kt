package com.jinisoft.jinimemo.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.jinisoft.jinimemo.ai.EventDraft
import java.time.ZoneId

/**
 * 폰(기기) 기본 캘린더에 일정을 넣습니다(안드로이드 `CalendarContract`).
 * 구글 로그인을 하지 않았거나 구글 캘린더 API 가 막혔을 때 씁니다.
 *
 * `READ_CALENDAR`/`WRITE_CALENDAR` 런타임 권한이 먼저 있어야 합니다.
 */
object PhoneCalendar {

    /** 일정을 넣을 수 있는 캘린더 하나. */
    data class Target(val id: Long, val name: String)

    class CalendarWriteException(message: String) : Exception(message)

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /** 쓰기 권한이 있는 캘린더 목록. 기기 기본(로컬) 캘린더를 먼저 보여 줍니다. */
    fun targets(context: Context): List<Target> {
        if (!hasPermission(context)) return emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.IS_PRIMARY,
        )
        val result = mutableListOf<Target>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                "${CalendarContract.Calendars.VISIBLE} = 1 AND " +
                    "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}",
                null,
                "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID} ASC",
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
                val nameIndex = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    result += Target(cursor.getLong(idIndex), cursor.getString(nameIndex).orEmpty())
                }
            }
        }
        return result
    }

    /** 기본 캘린더. 하나도 없으면 null. */
    fun defaultTarget(context: Context): Target? = targets(context).firstOrNull()

    /**
     * 일정을 넣고 이벤트 id 를 돌려줍니다.
     * 10분 전 알림도 함께 넣습니다.
     */
    fun insert(context: Context, draft: EventDraft, zone: ZoneId): Long {
        if (!hasPermission(context)) throw CalendarWriteException("캘린더 권한이 없습니다.")
        val target = defaultTarget(context)
            ?: throw CalendarWriteException("일정을 넣을 수 있는 폰 캘린더가 없습니다. 폰 설정에서 캘린더 계정을 확인해 주세요.")

        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, target.id)
            put(CalendarContract.Events.TITLE, draft.title.ifBlank { "지니메모 일정" })
            if (draft.description.isNotBlank()) put(CalendarContract.Events.DESCRIPTION, draft.description)
            put(CalendarContract.Events.DTSTART, toMillis(draft.start, zone))
            put(CalendarContract.Events.DTEND, toMillis(draft.end, zone))
            put(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
            put(CalendarContract.Events.HAS_ALARM, 1)
        }
        val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            ?: throw CalendarWriteException("폰 캘린더에 일정을 넣지 못했습니다.")
        val eventId = ContentUris.parseId(uri)
        runCatching {
            context.contentResolver.insert(
                CalendarContract.Reminders.CONTENT_URI,
                ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, 10)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                },
            )
        }
        return eventId
    }

    private fun toMillis(time: java.time.LocalDateTime, zone: ZoneId): Long =
        time.atZone(zone).toInstant().toEpochMilli()
}
