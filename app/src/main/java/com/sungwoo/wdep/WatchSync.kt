package com.sungwoo.wdep

import android.content.Context
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.time.LocalDateTime

/** 갤럭시 워치 앱과 주고받기 */
object WatchSync {
    /** 취침 설정을 워치로 보낸다 (워치가 같은 시각에 진동하도록) */
    fun pushSettings(ctx: Context) {
        runCatching {
            val s = Store(ctx)
            val req = PutDataMapRequest.create("/wdep-phone/settings").apply {
                dataMap.putString("bed", s.bedtime.toString())
                dataMap.putString("wake", s.waketime.toString())
                dataMap.putInt("repeat", s.repeatMinutes)
                dataMap.putBoolean("enforce", s.enforce)
                dataMap.putString("slept", s.sleptKey)
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(ctx).putDataItem(req)
        }
    }

    /** 워치 기록을 폰 기록에 넣는다 */
    fun apply(ctx: Context, e: WatchEvent) {
        val s = Store(ctx)
        when (e) {
            is WatchEvent.Study -> s.addStudySession(e.start, e.end)
            is WatchEvent.Voice -> s.saveNote(Note(e.time.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), e.time, e.text))
            is WatchEvent.Bed -> {
                s.addBedCheck(BedCheck(e.at.withNano(0).toString(), e.doing, e.eval, e.decision))
                if (e.decision == "지금 잘게요" && !s.sleptTonight()) {
                    s.markSlept(); Bedtime.clearNotification(ctx)
                }
                Bedtime.scheduleNext(ctx)
            }
            WatchEvent.Hello -> s.watchSeen = true
        }
    }
}

/** 워치에서 오는 공부 시간, 말로 한 기록, 취침 점검 답 */
class WatchListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        val client = Wearable.getDataClient(this)
        events.forEach { ev ->
            if (ev.type != DataEvent.TYPE_CHANGED) return@forEach
            val item = ev.dataItem
            val path = item.uri.path ?: return@forEach
            if (!path.startsWith("/wdep-watch/")) return@forEach
            val m = DataMapItem.fromDataItem(item).dataMap
            val values = m.keySet().associateWith { k -> m.get<Any>(k)?.toString().orEmpty() }
            WatchEvents.parse(path, values)?.let { runCatching { WatchSync.apply(this, it) } }
            // 받은 기록은 지운다 (같은 기록이 두 번 들어가지 않게). 인사는 남겨 둠
            if (!path.endsWith("/hello")) client.deleteDataItems(item.uri)
        }
    }
}
