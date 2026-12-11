package com.sungwoo.wdep.watch

import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.Chip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** 타일: 앱을 열지 않고 공부 시작·끝 */
class StudyTile : TileService() {
    override fun onTileRequest(req: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        if (req.currentState.lastClickableId == TOGGLE) Study.toggle(this)
        val start = WatchStore(this).studyStart
        val dp = req.deviceConfiguration
        val click = ModifiersBuilders.Clickable.Builder()
            .setId(TOGGLE).setOnClick(ActionBuilders.LoadAction.Builder().build()).build()
        val title = Text.Builder(this, if (start == null) "공부" else "공부 중 ${BedPlan.elapsed(start, LocalDateTime.now())}")
            .setTypography(Typography.TYPOGRAPHY_TITLE2).setColor(argb(0xFFFFFFFF.toInt())).build()
        val sub = Text.Builder(
            this, if (start == null) "누르면 시작 시각을 적어요" else "${start.format(DateTimeFormatter.ofPattern("H:mm"))}부터. 끝내면 폰 기록지로"
        ).setTypography(Typography.TYPOGRAPHY_CAPTION1).setColor(argb(0xFFBBBBBB.toInt())).build()
        val chip = Chip.Builder(this, click, dp).setPrimaryLabelContent(if (start == null) "공부 시작" else "공부 끝").build()
        val layout = PrimaryLayout.Builder(dp)
            .setPrimaryLabelTextContent(title)
            .setContent(sub)
            .setPrimaryChipContent(chip)
            .build()
        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RES)
            .setFreshnessIntervalMillis(if (start == null) 0 else 60_000)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout))
            .build()
        return CallbackToFutureAdapter.getFuture { it.set(tile); "tile" }
    }

    override fun onTileResourcesRequest(req: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        CallbackToFutureAdapter.getFuture { it.set(ResourceBuilders.Resources.Builder().setVersion(RES).build()); "res" }

    companion object {
        const val TOGGLE = "toggle"
        const val RES = "1"
    }
}
