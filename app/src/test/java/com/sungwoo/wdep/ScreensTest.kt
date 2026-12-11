package com.sungwoo.wdep

import android.app.AppOpsManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.WindowManager
import android.os.Process
import androidx.compose.ui.test.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone

/**
 * 실제 앱 화면을 예시 데이터로 그려서 PNG로 남기는 테스트.
 * 앱 동작은 바꾸지 않고, 화면만 그린다. 결과: app/build/screens 폴더의 PNG 파일
 * 예시 데이터는 지어낸 하루 기록이다.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val out = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"))
        // 폰 사용 기록을 읽을 수 있는 상태로 둔다 (실제 휴대폰에서 '사용 정보 접근'을 켠 것과 같음)
        runCatching {
            shadowOf(ctx.getSystemService(AppOpsManager::class.java))
                .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName, AppOpsManager.MODE_ALLOWED)
        }
        seed(Store(ctx))
    }

    /** 화면에 떠 있는 창(앱 화면, 대화 상자)들. 아래 창부터 */
    private fun windows(): List<View> {
        val g = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        val f = g.javaClass.getDeclaredField("mViews").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        return (f.get(g) as List<View>).filter { it.visibility == View.VISIBLE && it.width > 0 }
    }

    /** 떠 있는 창을 차례로 겹쳐 그려서 PNG로 저장 */
    private fun shot(name: String, idle: Boolean = true) {
        if (idle) rule.waitForIdle() else { rule.mainClock.advanceTimeBy(800); shadowOf(android.os.Looper.getMainLooper()).idle() }
        val ws = windows()
        val base = ws.first()
        val bmp = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.WHITE)
        ws.forEachIndexed { i, v ->
            val lp = v.layoutParams as? WindowManager.LayoutParams
            if (i > 0 && lp != null && lp.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                c.drawColor(android.graphics.Color.argb((lp.dimAmount * 255).toInt(), 0, 0, 0))
            }
            val loc = IntArray(2).also { v.getLocationOnScreen(it) }
            c.save(); c.translate(loc[0].toFloat(), loc[1].toFloat()); v.draw(c); c.restore()
        }
        FileOutputStream(File(out, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun dialogShot(name: String) = shot(name)
    private fun tab(label: String) = rule.onNode(hasText(label) and hasClickAction()).performClick()

    // ───────────── 지어낸 예시 데이터 ─────────────
    private val day: LocalDate = Usage.sheetToday().minusDays(1)
    private fun at(h: Int, m: Int = 0): LocalDateTime =
        if (h < UsageCalc.SHEET_START_HOUR) day.plusDays(1).atTime(h, m) else day.atTime(h, m)
    private fun slot(h: Int) = (h - UsageCalc.SHEET_START_HOUR + 24) % 24

    private fun seed(s: Store) {
        s.bedtime = LocalTime.of(0, 30); s.waketime = LocalTime.of(7, 30)

        // 폰 사용 (칸마다 쓴 분과 가장 오래 쓴 앱)
        val hours = MutableList(24) { 0 }; val top = MutableList(24) { "" }; val topMin = MutableList(24) { 0 }
        fun use(h: Int, min: Int, app: String, appMin: Int = min) { hours[slot(h)] = min; top[slot(h)] = app; topMin[slot(h)] = appMin }
        use(8, 12, "카카오톡", 8); use(9, 25, "유튜브", 20); use(12, 18, "인스타그램", 14)
        use(13, 9, "카카오톡", 6); use(15, 6, "카카오톡", 5); use(17, 22, "유튜브", 18)
        use(21, 15, "카카오톡", 9); use(22, 41, "유튜브", 35); use(23, 52, "유튜브", 47); use(0, 38, "인스타그램", 30)
        val study = MutableList(24) { 0 }.also { it[slot(14)] = 50; it[slot(15)] = 45 }
        s.saveUsage(DaySummary(
            day.toString(), hours.sum(), hours, top, topMin, study, "열품타",
            listOf(AppMin("유튜브", 120), AppMin("카카오톡", 28), AppMin("인스타그램", 44)),
            45, 38, listOf(AppMin("유튜브", 47), AppMin("인스타그램", 30)),
        ))

        // 워치 수면 (삼성 헬스 파일로 불러온 것과 같은 방식), 최근 7밤
        val zone = ZoneId.of("Asia/Seoul")
        val nights = listOf(-35 to 400, 20 to 380, -10 to 430, 75 to 350, 5 to 410, 40 to 370, 50 to 390)
        s.addImportedSleep(nights.mapIndexed { i, (bedOff, len) ->
            val start = day.minusDays((6 - i).toLong()).atTime(0, 30).plusDays(1).plusMinutes(bedOff.toLong())
            start.atZone(zone).toInstant() to start.plusMinutes(len.toLong()).atZone(zone).toInstant()
        })

        // 직접 적은 칸과 기분
        s.saveSlot(day, slot(10), SlotEntry("인간공학심리학 수업", "지루함", 4))
        s.saveSlot(day, slot(12), SlotEntry("친구랑 학식", "편안함", 6, "학생식당"))
        s.saveSlot(day, slot(18), SlotEntry("", "뿌듯함", 7))
        s.saveSlot(day, slot(22), SlotEntry("", "불안", 6))

        // 기록하기 글
        s.saveNote(Note(1, at(17, 10), "집단심리학 발표 조 단톡에서 내 파트만 아직이라고 해서 갑자기 심장이 뛰었다. 다들 나를 답답하게 볼 것 같았다.", "월영동"))
        s.saveNote(Note(2, at(23, 20), "자려고 누웠는데 유튜브를 계속 넘겼다. 내일 발표 준비가 덜 됐다는 생각을 안 하려고 그런 것 같다.", "집"))

        // 워치 심박 (칸마다 평균/최고)
        val avg = List(24) { i -> listOf(0, 72, 75, 70, 78, 74, 76, 80, 82, 96, 104, 88, 112, 84, 78, 92, 88, 76, 64, 0, 0, 0, 0, 0)[i] }
        val max = avg.map { if (it == 0) 0 else it + 18 }
        s.saveHeart(HeartDay(day.toString(), avg, max, List(24) { 0 }, 66))

        // 걸음과 워치 운동
        val steps = List(24) { i -> listOf(0, 420, 1300, 260, 180, 1600, 900, 240, 160, 210, 2100, 380, 4200, 150, 90, 320, 40, 0, 0, 0, 0, 0, 0, 0)[i] }
        s.saveMove(MoveDay(day.toString(), steps, listOf(
            Exercise(at(18, 10), at(19, 0), "웨이트 트레이닝", 320, 112, "창원시 마산합포구 월영동"),
        )))

        // 이름 붙인 장소와 지나간 곳
        s.saveNamedPlaces(listOf(NamedPlace("집", 35.18, 128.56), NamedPlace("학교", 35.17, 128.55)))
        s.savePlacePoints(listOf(
            PlacePoint(at(8, 10), 35.18, 128.56, "월영동"),
            PlacePoint(at(9, 5), 35.17, 128.55, "월영동"),
            PlacePoint(at(16, 50), 35.17, 128.55, "월영동"),
            PlacePoint(at(17, 30), 35.18, 128.56, "월영동"),
        ))

        // 정령: 사람과 이어진 글 하나, 알아차림, 그전까지 받은 힘 (예시)
        s.saveNote(Note(3, at(12, 30), "친구랑 학식 먹으면서 발표 얘기했다. 생각보다 다들 바빠 보였다.", "학생식당"))
        s.addWorkThrough(noticed = true, changed = true, date = day)
        s.mergeSpiritLedger(mapOf(day.minusDays(20).toString() to 190))

        // 인지행동치료: 지난 며칠 밤에 적은 치우친 생각과, 어제 하기로 한 행동 실험
        s.saveNote(Note(10, day.minusDays(1).atTime(23, 40), "임용 망치면 인생 망함. 이번에도 공부 제대로 못 했다.", "집"))
        s.saveNote(Note(11, day.minusDays(3).atTime(23, 10), "시험 하나 망하면 끝장이다. 남들은 벌써 다 했겠지.", "집"))
        s.saveNote(Note(12, day.minusDays(5).atTime(22, 50), "성적 완벽하게 받아야 하는데 또 틀렸다. 이러다 임용 떨어지면 끝이다.", "집"))
        s.saveExperiment(Experiment(500, day.minusDays(1), "perfect", "계획 하나를 80%만 하고 끝내기", "큰일 날 것 같다"))
        s.saveDoc(BgDoc(201, BgDoc.LIFE, "중학교 시절", "2014~2016", "시험 성적이 떨어지면 집에서 말이 줄었다. 칭찬은 1등 했을 때만 들었다."))

        // 스터디 플래너: 오전 계획은 지켰고, 오후 계획은 조금만 했고, 저녁 계획은 지금
        s.addStudySession(at(9, 10), at(10, 25))
        s.addStudySession(at(14, 20), at(14, 45))
        s.savePlanBlock(PlanBlock(1, day, LocalTime.of(9, 0), LocalTime.of(10, 30), "집단심리학 SYMLOG 보고서"))
        s.savePlanBlock(PlanBlock(2, day, LocalTime.of(14, 0), LocalTime.of(15, 30), "성격심리학 복습"))
        s.savePlanBlock(PlanBlock(3, day, LocalTime.of(18, 30), LocalTime.of(20, 0), "통계 과제"))
        s.savePlanBlock(PlanBlock(4, day, LocalTime.of(21, 0), LocalTime.of(22, 0), "영어 단어"))

        // 내 심리검사, 내 생애사
        s.saveDoc(BgDoc(100, BgDoc.TEST, "TCI", "2025-03-14",
            "자극추구 42, 위험회피 81, 사회적 민감성 68, 인내력 35\n자율성 30, 연대감 62, 자기초월 40"))
        s.saveDoc(BgDoc(101, BgDoc.TEST, "MBTI", "2024-09-02", "INFP",
            listOf(BgFile("MBTI 결과지.pdf", "x.pdf", "application/pdf"))))
        s.saveDoc(BgDoc(102, BgDoc.TEST, "SCT (문장완성검사)", "2025-03-14", "나의 어머니는 … 늘 다른 집 아이와 비교했다."))
        s.saveDoc(BgDoc(200, BgDoc.LIFE, "초등학교 시절", "2008~2013",
            "전학을 두 번 했다. 새 반에 들어갈 때마다 먼저 말을 걸기 어려웠다."))

        s.driveEnabled = true
        s.driveStatus = "예시: 오전 6:31에 어제 기록을 올렸어요"
    }

    // ───────────── 화면 ─────────────

    @Test
    fun screens() {
        rule.setContent { AppTheme { MainScreen(0, now = { at(19, 0) }) } }

        // 1. 정령 (첫 화면). 3D 파일이 없고 컴퓨터 시험이라 3D 대신 빛 덩어리로 보인다
        rule.waitUntil(10_000) { rule.onAllNodesWithText("오늘 받은 힘").fetchSemanticsNodes().isNotEmpty() }
        shot("01-정령")
        rule.onNodeWithText("생각 따지기").performScrollTo()
        shot("18-정령-실험")
        rule.onNodeWithText("이걸로 할게").performScrollTo()
        shot("20-정령-숙제")
        rule.onNodeWithText("새 약속").performScrollTo()
        shot("19-정령-각본")
        rule.onNodeWithText("정령 모습 파일").performScrollTo()
        shot("02-정령-아래")

        // 2. 공부 계획
        tab("공부"); shot("15-공부-플래너")

        // 3. 수면
        tab("잠"); shot("03-수면")

        // 3. 활동-기분기록지 (어제 기록지로 넘김)
        tab("기록")
        rule.waitForIdle()
        rule.onAllNodes(isRoot()).onFirst().performTouchInput { swipeRight(startX = left + 40f, endX = right - 40f) }
        rule.waitForIdle()
        shot("04-기록지-오전")
        // 날짜마다 기록지 목록이 있으므로 (옆 날짜는 화면 밖) 모두 같은 칸으로 내린다
        fun scrollSheets(index: Int) {
            val all = rule.onAllNodes(hasScrollToIndexAction() and hasAnyAncestor(hasScrollToIndexAction()))
            repeat(all.fetchSemanticsNodes().size) { i -> runCatching { all[i].performScrollToIndex(index) } }
            rule.waitForIdle()
        }
        scrollSheets(11)   // 오후 4시 칸부터
        shot("05-기록지-오후")
        scrollSheets(17)   // 오후 10시 칸부터
        shot("06-기록지-밤")

        // 4. 설정: 분석 배경 자료와 드라이브
        tab("설정")
        rule.onNodeWithText("구글 드라이브로 매일 기록 보내기").performScrollTo()
        runCatching { rule.onNodeWithText("어제 기록 지금 보내기").performScrollTo() }
        shot("08-설정-배경자료-드라이브")
        rule.onNodeWithText("내 심리검사").performScrollTo().performClick()
        dialogShot("09-내심리검사")
        // 글 입력 칸의 커서가 깜박여서 화면이 계속 바뀌므로, 시계를 멈추고 찍는다
        // 심리검사 고치기와 생애사 쓰기 화면은 찍히지 않아도 나머지 캡처는 남긴다
        runCatching {
            rule.mainClock.autoAdvance = false
            rule.onNodeWithText("TCI").performClick()
            rule.mainClock.advanceTimeBy(800)
            shot("10-심리검사-고치기", idle = false)
            rule.onNodeWithText("취소").performClick()
            rule.mainClock.advanceTimeBy(800)
            rule.onNodeWithText("←").performClick()
            rule.mainClock.advanceTimeBy(800)
            rule.onNodeWithText("내 생애사").performScrollTo().performClick()
            dialogShot("11-내생애사")
            rule.onNodeWithText("+ 생애사 넣기").performClick()
            rule.mainClock.advanceTimeBy(800)
            shot("12-생애사-새로쓰기", idle = false)
        }
    }

    @Test
    fun figures() {
        rule.setContent {
            AppTheme {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize()) {
                    SpiritFigure(2, 0, androidx.compose.ui.Modifier.fillMaxWidth().weight(1.3f), animate = false)
                    androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.fillMaxWidth().weight(1f)) {
                        listOf(0, 1, 3, 4).forEach { st ->
                            SpiritFigure(st, 0, androidx.compose.ui.Modifier.weight(1f).fillMaxHeight(), animate = false)
                        }
                    }
                }
            }
        }
        shot("30-정령-모습")
    }

    @Test
    fun habitScreen() {
        val now = LocalDateTime.now().withHour(23).withMinute(20)
        val lines = HabitCalc.message(now, "유튜브", 25, HeavyPattern(17, "유튜브", 5, 50, 14),
            Note(9, now.minusMinutes(75), "나만 뒤처진 것 같다. 다들 벌써 끝냈다.", "월영동"), 70, 4000)
        rule.setContent { AppTheme { HabitNudgeScreen(lines, {}, {}, animate = false) } }
        shot("14-오래쓰기-알림")
    }

    @Test
    fun planNudgeScreen() {
        val d = LocalDate.of(2026, 12, 10)
        val b = PlanBlock(3, d, LocalTime.of(18, 30), LocalTime.of(20, 0), "통계 과제")
        val lines = PlannerCalc.nudge(d.atTime(18, 52), b, "인스타그램", 14, 0, 1)
        rule.setContent { AppTheme { HabitNudgeScreen(lines, {}, {}, animate = false, plan = true) } }
        shot("16-공부시간-정령")
    }

    @Test
    fun voiceFixScreen() {
        val d = LocalDate.of(2026, 12, 10)
        val b = PlanBlock(3, d, LocalTime.of(18, 30), LocalTime.of(20, 0), "통계 과제")
        val lines = PlannerCalc.nudge(d.atTime(18, 52), b, "인스타그램", 14, 0, 1)
        rule.setContent { AppTheme { VoiceFixDialog(lines, { _, _ -> }, {}) } }
        rule.onNodeWithText(lines[1].text).performClick()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(800)
        shot("17-이건-아니야", idle = false)
    }

    @Test
    fun noteScreen() {
        rule.setContent {
            AppTheme {
                NoteScreen(
                    Note(3, LocalDateTime.now().withHour(16).withMinute(40), "집단심리학 발표 조 단톡에서 내 파트만 아직이라고 해서 갑자기 심장이 뛰었다. 다들 나를 답답하게 볼 것 같았다.", "월영동"),
                    isNew = true, onDismiss = {}, onSave = {}, onDelete = {},
                )
            }
        }
        dialogShot("07-기록하기")
    }

    @Test
    fun bedtimeScreen() {
        rule.setContent {
            AppTheme {
                BedtimeScreen(
                    bedtime = LocalTime.of(0, 30), repeat = 10, earlier = 1, preview = false,
                    lastNight = "어젯밤: 오전 1시 15분에 잠들어 6시간 10분 잤어요",
                    waitSeconds = 0, onSleep = { _, _ -> }, onLater = { _, _ -> },
                )
            }
        }
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("침대에서 유튜브 쇼츠 보는 중")
        rule.onNodeWithText(EVAL_CHOICES.last()).performClick()
        shot("13-취침점검")
    }
}
