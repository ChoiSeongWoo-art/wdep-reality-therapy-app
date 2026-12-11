package com.sungwoo.wdep

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.zip.ZipInputStream

/** 삼성 헬스 '데이터 다운로드' 파일(zip, csv, json)에서 수면 시작·끝 시각을 꺼낸다 */
object SleepImporter {
    data class Result(val found: Int, val added: Int, val first: Instant?, val last: Instant?, val error: String?)

    private val SKIP = listOf("stage", "snor", "goal", "coach", "survey", "apnea", "raw", "movement", "oxygen", "heart", "hrv", "respirat", "temperature")

    fun importUris(ctx: Context, uris: List<Uri>): Result {
        val all = mutableListOf<Pair<Instant, Instant>>()
        var error: String? = null
        for (uri in uris) {
            try {
                val name = displayName(ctx, uri)
                ctx.contentResolver.openInputStream(uri)?.use { all += readAny(name, it) }
            } catch (e: java.util.zip.ZipException) {
                error = "압축 파일을 열지 못했어요. 비밀번호가 걸린 파일이면 압축을 푼 뒤 이름에 sleep이 들어간 파일을 골라 주세요."
            } catch (e: Exception) {
                error = "파일을 읽지 못했어요: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        val valid = all.filter { (s, e) ->
            val min = (e.toEpochMilli() - s.toEpochMilli()) / 60000
            min in 10..20 * 60
        }.distinct()
        val added = Store(ctx).addImportedSleep(valid)
        if (valid.isEmpty() && error == null) error = "고른 파일에서 수면 기록을 찾지 못했어요. 이름에 sleep이 들어간 파일인지 확인해 주세요."
        return Result(valid.size, added, valid.minOfOrNull { it.first }, valid.maxOfOrNull { it.second }, error)
    }

    private fun displayName(ctx: Context, uri: Uri): String =
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment ?: ""

    /** zip이면 안의 수면 파일을, 아니면 파일 자체를 읽는다 */
    fun readAny(name: String, input: InputStream): List<Pair<Instant, Instant>> {
        val bin = BufferedInputStream(input)
        bin.mark(4)
        val head = ByteArray(2).also { bin.read(it) }
        bin.reset()
        if (head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
            val out = mutableListOf<Pair<Instant, Instant>>()
            ZipInputStream(bin).use { zip ->
                var e = zip.nextEntry
                while (e != null) {
                    val n = e.name.substringAfterLast('/')
                    if (!e.isDirectory && isSleepFile(n)) out += readText(String(zip.readBytes(), Charsets.UTF_8))
                    e = zip.nextEntry
                }
            }
            return out
        }
        return readText(String(bin.readBytes(), Charsets.UTF_8))
    }

    fun isSleepFile(n: String): Boolean {
        val l = n.lowercase()
        return "sleep" in l && (l.endsWith(".csv") || l.endsWith(".json")) && SKIP.none { it in l }
    }

    fun readText(text: String): List<Pair<Instant, Instant>> {
        val t = text.trimStart('﻿', ' ', '\n', '\r', '\t')
        return if (t.startsWith("[") || t.startsWith("{")) readJson(t) else readCsv(t)
    }

    // ---------- CSV ----------
    fun readCsv(text: String): List<Pair<Instant, Instant>> {
        val lines = text.lines()
        val headerIdx = lines.indexOfFirst { l ->
            val c = splitCsv(l).map { it.lowercase() }
            c.any { it.endsWith("start_time") } && c.any { it.endsWith("end_time") }
        }
        if (headerIdx < 0) return emptyList()
        val header = splitCsv(lines[headerIdx]).map { it.trim().lowercase() }
        val si = pickColumn(header, "start_time")
        val ei = pickColumn(header, "end_time")
        val out = mutableListOf<Pair<Instant, Instant>>()
        for (l in lines.drop(headerIdx + 1)) {
            if (l.isBlank()) continue
            val c = splitCsv(l)
            val s = c.getOrNull(si)?.let(::parseTime) ?: continue
            val e = c.getOrNull(ei)?.let(::parseTime) ?: continue
            if (e.isAfter(s)) out += s to e
        }
        return out
    }

    /** 수면 표의 시작 열을 고른다 (com.samsung.health.sleep.start_time 우선) */
    private fun pickColumn(header: List<String>, suffix: String): Int {
        header.indexOfFirst { it.endsWith("sleep.$suffix") }.let { if (it >= 0) return it }
        header.indexOfFirst { it == suffix }.let { if (it >= 0) return it }
        return header.indexOfFirst { it.endsWith(suffix) }
    }

    /** 따옴표 안의 쉼표는 나누지 않는 CSV 한 줄 쪼개기 */
    fun splitCsv(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && q && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                ch == '"' -> q = !q
                ch == ',' && !q -> { out += sb.toString(); sb.clear() }
                else -> sb.append(ch)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    // ---------- JSON ----------
    fun readJson(text: String): List<Pair<Instant, Instant>> {
        val out = mutableListOf<Pair<Instant, Instant>>()
        fun walk(v: Any?) {
            when (v) {
                is JSONArray -> for (i in 0 until v.length()) walk(v.opt(i))
                is JSONObject -> {
                    val keys = v.keys().asSequence().toList()
                    val sk = keys.firstOrNull { it.lowercase().endsWith("start_time") }
                    val ek = keys.firstOrNull { it.lowercase().endsWith("end_time") }
                    if (sk != null && ek != null) {
                        val s = parseTime(v.opt(sk)?.toString() ?: "")
                        val e = parseTime(v.opt(ek)?.toString() ?: "")
                        if (s != null && e != null && e.isAfter(s)) out += s to e
                    } else keys.forEach { walk(v.opt(it)) }
                }
            }
        }
        walk(if (text.startsWith("[")) JSONArray(text) else JSONObject(text))
        return out
    }

    // ---------- 시각 ----------
    /** 삼성 헬스는 시작·끝 시각을 UTC로 저장한다. 숫자면 밀리초로 본다. */
    fun parseTime(raw: String): Instant? {
        val s = raw.trim().trim('"')
        if (s.isEmpty()) return null
        s.toLongOrNull()?.let { return if (it > 100_000_000_000L) Instant.ofEpochMilli(it) else null }
        return try {
            when {
                s.endsWith("Z") || Regex("[+-]\\d{2}:?\\d{2}$").containsMatchIn(s) && 'T' in s ->
                    java.time.OffsetDateTime.parse(s).toInstant()
                else -> LocalDateTime.parse(s.replace(' ', 'T')).toInstant(ZoneOffset.UTC)
            }
        } catch (_: Exception) { null }
    }
}
