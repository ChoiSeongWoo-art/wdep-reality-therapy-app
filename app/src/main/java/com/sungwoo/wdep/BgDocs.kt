package com.sungwoo.wdep

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 배경 자료에 붙인 파일 (앱 안에 복사해 둔 것) */
data class BgFile(val name: String, val stored: String, val mime: String) {
    fun toJson(): JSONObject = JSONObject().put("name", name).put("stored", stored).put("mime", mime)

    companion object {
        fun from(o: JSONObject) = BgFile(o.getString("name"), o.getString("stored"), o.optString("mime", "application/octet-stream"))
    }
}

/**
 * 분석 배경 자료: 심리검사 결과(kind = TEST)와 직접 쓴 생애사(kind = LIFE).
 * 드라이브 보내기를 켠 경우에만 'WDEP 기록/심리검사', 'WDEP 기록/생애사' 폴더로 올린다.
 */
data class BgDoc(
    val id: Long,
    val kind: String,
    val title: String,
    val date: String,
    val text: String,
    val files: List<BgFile> = emptyList(),
    val updated: Long = System.currentTimeMillis(),
    val uploaded: Long = 0,
    val driveIds: List<String> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("kind", kind).put("title", title).put("date", date).put("text", text)
        .put("files", JSONArray().also { a -> files.forEach { a.put(it.toJson()) } })
        .put("updated", updated).put("uploaded", uploaded).put("driveIds", JSONArray(driveIds))

    /** 드라이브에 올릴 글 */
    fun asText(): String = buildString {
        appendLine(if (kind == TEST) "심리검사: $title" else "생애사: $title")
        if (date.isNotBlank()) appendLine("날짜: $date")
        if (files.isNotEmpty()) appendLine("첨부: ${files.joinToString(", ") { it.name }} (같은 폴더에 따로 올림)")
        appendLine()
        append(text.trim())
    }.trimEnd() + "\n"

    /** 드라이브 파일 이름 앞부분 ("MBTI 2025-03-02") */
    fun baseName(): String =
        listOf(title.ifBlank { if (kind == TEST) "심리검사" else "생애사" }, date).filter { it.isNotBlank() }
            .joinToString(" ").replace(Regex("""[\\/:*?"<>|]"""), "_").take(60)

    companion object {
        const val TEST = "test"
        const val LIFE = "life"
        fun folderOf(kind: String) = if (kind == TEST) "심리검사" else "생애사"

        fun from(o: JSONObject): BgDoc {
            val f = o.optJSONArray("files")
            return BgDoc(
                o.getLong("id"), o.getString("kind"), o.optString("title"), o.optString("date"), o.optString("text"),
                if (f == null) emptyList() else (0 until f.length()).map { BgFile.from(f.getJSONObject(it)) },
                o.optLong("updated"), o.optLong("uploaded"), o.optJSONArray("driveIds").strings(),
            )
        }
    }
}

val TEST_NAMES = listOf("TCI", "MMPI-2", "SCT (문장완성검사)", "MBTI", "에니어그램", "갤럽 강점검사", "홀랜드 직업적성")

object BgFiles {
    private fun dir(ctx: Context) = File(ctx.filesDir, "docs").apply { mkdirs() }

    fun file(ctx: Context, stored: String) = File(dir(ctx), stored)

    /** 고른 파일을 앱 안에 복사한다 */
    fun copy(ctx: Context, uri: Uri): BgFile? = runCatching {
        val cr = ctx.contentResolver
        val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "첨부파일"
        val stored = "${System.currentTimeMillis()}-${name.replace(Regex("""[\\/:*?"<>|]"""), "_")}"
        cr.openInputStream(uri)!!.use { input -> file(ctx, stored).outputStream().use { input.copyTo(it) } }
        BgFile(name, stored, cr.getType(uri) ?: "application/octet-stream")
    }.getOrNull()

    fun delete(ctx: Context, f: BgFile) {
        runCatching { file(ctx, f.stored).delete() }
    }
}
