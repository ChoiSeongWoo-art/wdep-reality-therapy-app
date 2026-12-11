package com.sungwoo.wdep

import android.content.Context
import android.content.pm.PackageManager
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/** 구글 로그인이 풀려서 사용자가 다시 켜야 할 때 */
class NeedsSignIn : Exception()

class DriveError(val code: Int) : Exception("Drive $code")

/**
 * 매일 아침 전날 활동-기분기록지를 글 파일로 만들어 내 구글 드라이브의 'WDEP 기록' 폴더에 올린다.
 * 권한은 drive.file (이 앱이 만든 파일만 보고 고칠 수 있음)만 받는다.
 * 실패하면 올리지 못한 날을 기억해 두었다가 다음 날 함께 올린다 (최대 7일).
 */
object DriveSync {
    const val FOLDER = "WDEP 기록"
    private const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    private const val WORK = "driveDaily"
    private const val WORK_NOW = "driveNow"
    private const val API = "https://www.googleapis.com/drive/v3/files"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
    /** 기록지 하루가 오전 6시에 끝나므로 그 뒤에 올린다 */
    private const val RUN_HOUR = 6
    private const val RUN_MINUTE = 30

    fun request(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** 매일 오전 6시 30분쯤 한 번 */
    fun schedule(ctx: Context) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(RUN_HOUR, RUN_MINUTE)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val req = PeriodicWorkRequestBuilder<DriveWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
            .setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun cancel(ctx: Context) {
        WorkManager.getInstance(ctx).cancelUniqueWork(WORK)
        WorkManager.getInstance(ctx).cancelUniqueWork(WORK_NOW)
    }

    /** 지금 바로 어제 기록을 (이미 올렸어도 새로) 올린다 */
    fun runNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<DriveWorker>()
            .setInputData(workDataOf("force" to true))
            .setConstraints(network)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.REPLACE, req)
    }

    /** 심리검사·생애사를 저장하거나 지운 뒤 바로 올린다 (드라이브를 켠 경우에만) */
    fun runDocsNow(ctx: Context) {
        if (!Store(ctx).driveEnabled) return
        val req = OneTimeWorkRequestBuilder<DriveWorker>()
            .setInputData(workDataOf("docs" to true))
            .setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("driveDocs", ExistingWorkPolicy.REPLACE, req)
    }

    /** 심리검사·생애사 중 바뀐 것을 'WDEP 기록/심리검사', 'WDEP 기록/생애사'에 올리고, 지운 것은 드라이브에서도 지운다 */
    suspend fun syncDocs(ctx: Context) {
        val store = Store(ctx)
        val trash = store.driveTrash
        val changed = store.docs().filter { it.uploaded < it.updated }
        if (trash.isEmpty() && changed.isEmpty()) return
        val token = token(ctx)
        withContext(Dispatchers.IO) {
            trash.forEach { id ->
                runCatching { http("DELETE", "$API/$id", token) }
                    .onSuccess { store.driveTrash = store.driveTrash - id }
                    .onFailure { if (it is DriveError && it.code == 404) store.driveTrash = store.driveTrash - id }
            }
            val root = folderId(token, store)
            for (d in changed) {
                val folder = folderIn(token, store, BgDoc.folderOf(d.kind), root)
                d.driveIds.forEach { id -> runCatching { http("DELETE", "$API/$id", token) } }
                val ids = mutableListOf<String>()
                ids += create(token, folder, "${d.baseName()}.txt", "text/plain", d.asText().toByteArray())
                d.files.forEach { f ->
                    val file = BgFiles.file(ctx, f.stored)
                    if (file.exists()) ids += create(token, folder, "${d.baseName()} - ${f.name}", f.mime, file.readBytes())
                }
                // 올리는 동안 고쳤으면 다음에 다시 올리도록 updated는 그대로 둔다
                val now = store.docs().firstOrNull { it.id == d.id }
                if (now == null) store.driveTrash = store.driveTrash + ids
                else store.saveDoc(now.copy(uploaded = d.updated, driveIds = ids))
            }
        }
    }

    /** 그날 기록지를 글로 (드라이브 파일과 'Claude에게 보내기'가 같이 씀) */
    fun dayText(store: Store, date: LocalDate, sleeps: List<Seg>): String =
        Record.dayText(
            date, store.moodDay(date), store.usage(date), sleeps,
            store.studyAll(), store.dailyStudy(date), store.notes(date), store.heart(date),
            store.move(date), store.placePoints(), store.namedPlaces(),
        )

    /** 올리지 못한 날부터 어제까지 올린다. force = 어제 것을 다시 올림 */
    suspend fun uploadPending(ctx: Context, force: Boolean) {
        val store = Store(ctx)
        withContext(Dispatchers.IO) { runCatching { Usage.snapshot(ctx) } }
        val yesterday = Usage.sheetToday().minusDays(1)
        val last = store.driveLastDate
        var from = if (force || last == null) yesterday else last.plusDays(1)
        if (from.isBefore(yesterday.minusDays(6))) from = yesterday.minusDays(6)
        if (from.isAfter(yesterday)) return

        val token = token(ctx)
        val sleeps = loadSleeps(ctx, store)
        runCatching { Places.fillAreas(ctx) }
        // 워치 심박을 다시 읽어 남겨 둔다. 밤에 못 읽으면 화면에서 읽어 둔 것을 쓴다
        runCatching {
            if (HeartRepo.anyReady(SleepRepo.granted(ctx))) {
                HeartRepo.load(ctx, generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(yesterday) }.toList())
            }
        }
        withContext(Dispatchers.IO) {
            val folder = folderId(token, store)
            var d = from
            while (!d.isAfter(yesterday)) {
                putFile(token, folder, Record.fileName(d), dayText(store, d, sleeps))
                val l = store.driveLastDate
                if (l == null || d.isAfter(l)) store.driveLastDate = d
                d = d.plusDays(1)
            }
            // 오빠가 고쳐 준 정령 말투. 아침에 하루 얘기를 쓸 때 이 말투를 따르게 한다
            val fixes = store.voiceFixes()
            if (fixes.isNotEmpty()) putFile(token, folder, "정령 말투 고친 것.txt", Voice.examplesText(fixes))
            // 생각 기록: 자동적 사고, 인지 왜곡, 핵심 믿음, 행동 실험, 각본. 아침 얘기가 이걸 바탕으로 이어 간다
            runCatching {
                val r = SpiritData.cbtRead(store, LocalDateTime.now())
                putFile(token, folder, "생각 기록.txt", Cbt.reportText(r, store.experiments(), store.script))
            }
        }
        store.driveStatus = "${UsageCalc.clock(LocalDateTime.now())}에 ${yesterday} 기록까지 올렸어요."
    }

    private suspend fun token(ctx: Context): String = withContext(Dispatchers.IO) {
        val res = try {
            Tasks.await(Identity.getAuthorizationClient(ctx).authorize(request()), 60, TimeUnit.SECONDS)
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
        if (res.hasResolution()) throw NeedsSignIn()
        res.accessToken ?: throw NeedsSignIn()
    }

    /** 헬스 커넥트에서 다시 읽고, 못 읽으면 화면에서 읽어 둔 수면 기록을 쓴다 */
    private suspend fun loadSleeps(ctx: Context, store: Store): List<Seg> {
        val fresh = runCatching {
            val ready = SleepRepo.state(ctx, SleepRepo.granted(ctx)) == HcState.READY
            SleepRepo.load(ctx, 10, ready).nights.flatMap { n ->
                val s = n.start; val e = n.end
                (if (s != null && e != null) listOf(Seg(s, e)) else emptyList()) + n.naps
            }
        }.getOrDefault(emptyList())
        return SleepRepo.union(fresh + store.sleepCache)
    }

    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun http(
        method: String, url: String, token: String,
        contentType: String? = null, body: ByteArray? = null, override: String? = null,
    ): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 20_000
            c.readTimeout = 30_000
            c.setRequestProperty("Authorization", "Bearer $token")
            if (override != null) c.setRequestProperty("X-HTTP-Method-Override", override)
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", contentType)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw DriveError(code)
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            c.disconnect()
        }
    }

    private fun find(token: String, query: String): String? =
        http("GET", "$API?q=${q(query)}&spaces=drive&fields=${q("files(id)")}", token)
            .optJSONArray("files")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }

    /** 'WDEP 기록' 안의 하위 폴더 (심리검사, 생애사) */
    private fun folderIn(token: String, store: Store, name: String, parent: String): String {
        val key = "$parent/$name"
        store.driveFolder(key)?.let { id ->
            val ok = runCatching { !http("GET", "$API/$id?fields=${q("id,trashed")}", token).optBoolean("trashed") }
                .getOrDefault(false)
            if (ok) return id
        }
        val id = find(token, "name = '$name' and '$parent' in parents and mimeType = 'application/vnd.google-apps.folder' and trashed = false")
            ?: http(
                "POST", "$API?fields=id", token, "application/json; charset=UTF-8",
                JSONObject().put("name", name).put("mimeType", "application/vnd.google-apps.folder")
                    .put("parents", JSONArray().put(parent)).toString().toByteArray(),
            ).getString("id")
        store.setDriveFolder(key, id)
        return id
    }

    /** 새 파일을 만든다 (글이든 PDF·사진이든). 만든 파일 id */
    private fun create(token: String, folder: String, name: String, mime: String, data: ByteArray): String {
        val b = "wdep${System.nanoTime()}"
        val meta = JSONObject().put("name", name).put("mimeType", mime.substringBefore(";").trim()).put("parents", JSONArray().put(folder))
        val out = java.io.ByteArrayOutputStream()
        out.write("--$b\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$b\r\nContent-Type: $mime\r\n\r\n".toByteArray())
        out.write(data)
        out.write("\r\n--$b--\r\n".toByteArray())
        return http("POST", "$UPLOAD?uploadType=multipart&fields=id", token, "multipart/related; boundary=$b", out.toByteArray())
            .getString("id")
    }

    /** 'WDEP 기록' 폴더. 지웠거나 휴지통에 넣었으면 새로 만든다 */
    private fun folderId(token: String, store: Store): String {
        store.driveFolderId?.let { id ->
            val ok = runCatching { !http("GET", "$API/$id?fields=${q("id,trashed")}", token).optBoolean("trashed") }
                .getOrDefault(false)
            if (ok) return id
        }
        val found = find(token, "name = '$FOLDER' and mimeType = 'application/vnd.google-apps.folder' and trashed = false")
        val id = found ?: http(
            "POST", "$API?fields=id", token, "application/json; charset=UTF-8",
            JSONObject().put("name", FOLDER).put("mimeType", "application/vnd.google-apps.folder").toString().toByteArray(),
        ).getString("id")
        store.driveFolderId = id
        return id
    }

    /** 같은 이름 파일이 있으면 내용을 바꾸고, 없으면 새로 만든다 */
    private fun putFile(token: String, folder: String, name: String, text: String) {
        val existing = find(token, "name = '$name' and '$folder' in parents and trashed = false")
        if (existing != null) {
            http(
                "POST", "$UPLOAD/$existing?uploadType=media", token,
                "text/plain; charset=UTF-8", text.toByteArray(), override = "PATCH",
            )
            return
        }
        create(token, folder, name, "text/plain; charset=UTF-8", text.toByteArray())
    }

    /** 실패 이유를 쉬운 말로 */
    fun explain(e: Throwable): String = when {
        e is NeedsSignIn -> "구글 로그인이 풀렸어요. 아래 스위치를 껐다가 다시 켜 주세요."
        e is ApiException && e.statusCode == 10 ->
            "구글 클라우드에 이 앱 등록(OAuth 클라이언트)이 아직 안 돼 있어요. 등록을 마친 뒤 다시 켜 주세요."
        e is ApiException && e.statusCode == 16 -> "구글 로그인을 취소했어요."
        e is ApiException -> "구글 로그인에 실패했어요 (코드 ${e.statusCode})."
        e is DriveError && (e.code == 401 || e.code == 403) -> "드라이브가 올리기를 거절했어요 (코드 ${e.code}). 스위치를 껐다가 다시 켜 주세요."
        e is DriveError -> "드라이브 오류로 못 올렸어요 (코드 ${e.code}). 다음에 다시 올려요."
        e is IOException -> "인터넷이 안 돼서 못 올렸어요. 연결되면 다시 올려요."
        else -> "못 올렸어요 (${e.javaClass.simpleName}). 다음에 다시 올려요."
    }

    /** 이 앱 서명 인증서의 SHA-1 (구글 클라우드에 Android OAuth 클라이언트를 만들 때 넣는 값) */
    fun certSha1(ctx: Context): String? = runCatching {
        val info = ctx.packageManager.getPackageInfo(
            ctx.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        )
        val sig = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: error("서명 없음")
        MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString(":") { "%02X".format(it) }
    }.getOrNull()
}

class DriveWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val store = Store(applicationContext)
        if (!store.driveEnabled) return Result.success()
        return try {
            if (!inputData.getBoolean("docs", false)) {
                DriveSync.uploadPending(applicationContext, inputData.getBoolean("force", false))
            }
            DriveSync.syncDocs(applicationContext)
            Result.success()
        } catch (e: Exception) {
            store.driveStatus = DriveSync.explain(e)
            // 로그인이 풀린 건 다시 해도 안 되니 그만두고, 나머지는 조금 뒤에 다시 한다.
            // 그래도 안 되면 올리지 못한 날을 기억해 두었다가 다음 날 같이 올린다.
            if (e is NeedsSignIn || e is ApiException || runAttemptCount >= 3) Result.success() else Result.retry()
        }
    }
}
