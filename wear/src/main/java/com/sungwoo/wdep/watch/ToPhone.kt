package com.sungwoo.wdep.watch

import android.content.Context
import androidx.wear.tiles.TileService
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import java.time.LocalDateTime

/**
 * 폰 앱으로 보내기. 기록마다 따로 데이터 항목을 만들어 둔다.
 * 폰과 연결이 끊겨 있으면 워치에 남아 있다가, 다시 연결되면 자동으로 폰에 넘어간다.
 */
object ToPhone {
    private fun put(ctx: Context, kind: String, fill: DataMap.() -> Unit) {
        val now = System.currentTimeMillis()
        val req = PutDataMapRequest.create("/wdep-watch/$kind/$now").apply {
            dataMap.fill()
            dataMap.putLong("stamp", now)
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(ctx).putDataItem(req)
    }

    fun study(ctx: Context, start: LocalDateTime, end: LocalDateTime) = put(ctx, "study") {
        putString("start", start.withNano(0).toString()); putString("end", end.withNano(0).toString())
    }

    fun note(ctx: Context, time: LocalDateTime, text: String) = put(ctx, "note") {
        putString("time", time.withNano(0).toString()); putString("text", text)
    }

    fun bedCheck(ctx: Context, at: LocalDateTime, doing: String, eval: String, decision: String) = put(ctx, "bed") {
        putString("at", at.withNano(0).toString()); putString("doing", doing)
        putString("eval", eval); putString("decision", decision)
    }

    /** 워치 앱이 있다고 폰에 알림 (폰 알림이 워치에 두 번 오지 않게) */
    fun hello(ctx: Context) {
        val req = PutDataMapRequest.create("/wdep-watch/hello").apply { dataMap.putLong("stamp", System.currentTimeMillis()) }
            .asPutDataRequest()
        Wearable.getDataClient(ctx).putDataItem(req)
    }
}

/** 공부 시작·끝 (앱 화면과 타일이 함께 씀) */
object Study {
    /** 시작이면 true, 끝이면 false */
    fun toggle(ctx: Context): Boolean {
        val s = WatchStore(ctx)
        val now = LocalDateTime.now()
        val start = s.studyStart
        return if (start == null) {
            s.studyStart = now
            refreshTile(ctx); true
        } else {
            if (java.time.Duration.between(start, now).toMinutes() >= 1) ToPhone.study(ctx, start, now)
            s.studyStart = null
            refreshTile(ctx); false
        }
    }

    fun refreshTile(ctx: Context) {
        runCatching { TileService.getUpdater(ctx).requestUpdate(StudyTile::class.java) }
    }
}
