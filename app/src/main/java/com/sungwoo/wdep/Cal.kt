package com.sungwoo.wdep

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** 휴대폰 캘린더(구글 캘린더 포함)에서 그 날 일정을 읽는다. 읽기만 하고 고치지 않는다 */
object Cal {
    fun allowed(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun events(ctx: Context, date: LocalDate): List<CalEvent> {
        if (!allowed(ctx)) return emptyList()
        val z = ZoneId.systemDefault()
        val from = date.atStartOfDay(z).toInstant().toEpochMilli()
        val to = date.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from); ContentUris.appendId(it, to)
        }.build()
        val cols = arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY)
        return runCatching {
            ctx.contentResolver.query(uri, cols, null, null, CalendarContract.Instances.BEGIN)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        if (c.getInt(3) == 1) continue
                        fun t(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), z)
                        add(CalEvent(c.getString(0) ?: "일정", t(c.getLong(1)), t(c.getLong(2))))
                    }
                }
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    /** 캘린더를 켜 두었으면 그 날 일정, 아니면 없음 */
    fun today(ctx: Context, store: Store, date: LocalDate) = if (store.calendarOn) events(ctx, date) else emptyList()
}
