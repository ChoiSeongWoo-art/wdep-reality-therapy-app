package com.sungwoo.wdep.watch

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import java.time.LocalTime

/** 폰 앱에서 오는 취침 설정 (취침·기상 시각, 반복 간격, 오늘 밤 잠들었는지) */
class PhoneListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        val s = WatchStore(this)
        events.forEach { e ->
            if (e.type != DataEvent.TYPE_CHANGED || e.dataItem.uri.path != "/wdep-phone/settings") return@forEach
            val m = DataMapItem.fromDataItem(e.dataItem).dataMap
            runCatching {
                s.settings = BedSettings(
                    LocalTime.parse(m.getString("bed", "00:30")), LocalTime.parse(m.getString("wake", "07:30")),
                    m.getInt("repeat", 5), m.getBoolean("enforce", true),
                )
                s.gotSettings = true
                // 폰에서 '지금 잘게요'를 눌렀으면 워치도 그만 울린다 (더 늦은 밤 기준)
                val phoneSlept = m.getString("slept", "") ?: ""
                if (phoneSlept > s.sleptKey) s.sleptKey = phoneSlept
            }
        }
        if (s.sleptTonight()) WatchBed.clear(this)
        WatchBed.schedule(this)
    }
}
