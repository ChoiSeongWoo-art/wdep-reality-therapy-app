package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * VRoid 스튜디오에서 내보낸 VRM 파일(= glb에 정보를 더 붙인 3D 파일)을 앱이 그리기 쉽게 고친다.
 * - 재질을 '빛 계산 없이 원래 색 그대로' (만화 느낌, VRoid 화면과 비슷하게)로 바꾼다.
 * - 뼈 이름(팔, 가슴, 머리)과 눈 깜박임·웃는 얼굴 정보를 따로 꺼낸다.
 * 안드로이드 기능을 쓰지 않아서 컴퓨터에서 시험할 수 있다.
 */
object Vrm {
    data class Bind(val node: Int, val index: Int, val weight: Float)

    data class Rig(
        val vrm0: Boolean,                 // VRM 0.x 는 뒤(-Z)를 보고 서 있어서 돌려 세워야 한다
        val bones: Map<String, Int>,       // "leftUpperArm" → 노드 번호
        val blink: List<Bind>,
        val joy: List<Bind>,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("vrm0", vrm0)
            .put("bones", JSONObject().also { o -> bones.forEach { (k, v) -> o.put(k, v) } })
            .put("blink", binds(blink)).put("joy", binds(joy))

        companion object {
            private fun binds(l: List<Bind>) = JSONArray().also { a ->
                l.forEach { a.put(JSONArray().put(it.node).put(it.index).put(it.weight.toDouble())) }
            }
            private fun binds(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { i ->
                val b = a.getJSONArray(i); Bind(b.getInt(0), b.getInt(1), b.getDouble(2).toFloat())
            }
            fun from(o: JSONObject): Rig {
                val b = o.optJSONObject("bones") ?: JSONObject()
                return Rig(
                    o.optBoolean("vrm0"),
                    b.keys().asSequence().associateWith { b.getInt(it) },
                    binds(o.optJSONArray("blink")), binds(o.optJSONArray("joy")),
                )
            }
        }
    }

    class Prepared(val glb: ByteArray, val rig: Rig)

    /** 노드 이름을 이렇게 바꿔 두면 그릴 때 번호로 찾을 수 있다 */
    fun nodeName(i: Int) = "wdepN_$i"

    private const val MAGIC = 0x46546C67     // "glTF"
    private const val JSON_CHUNK = 0x4E4F534A
    private const val BIN_CHUNK = 0x004E4942

    fun isGlb(bytes: ByteArray): Boolean =
        bytes.size >= 20 && ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(0) == MAGIC

    fun prepare(bytes: ByteArray): Prepared {
        require(isGlb(bytes)) { "VRM(또는 glb) 파일이 아니에요" }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val jsonLen = bb.getInt(12)
        require(bb.getInt(16) == JSON_CHUNK) { "파일 안의 정보 부분을 못 찾았어요" }
        val json = JSONObject(String(bytes, 20, jsonLen, Charsets.UTF_8))
        var bin: ByteArray? = null
        val binAt = 20 + jsonLen
        if (bytes.size >= binAt + 8 && bb.getInt(binAt + 4) == BIN_CHUNK) {
            val n = bb.getInt(binAt)
            bin = bytes.copyOfRange(binAt + 8, binAt + 8 + n)
        }
        val rig = readRig(json)
        fix(json)
        return Prepared(build(json, bin), rig)
    }

    fun readRig(json: JSONObject): Rig {
        val ext = json.optJSONObject("extensions") ?: JSONObject()
        val nodes = json.optJSONArray("nodes") ?: JSONArray()
        val v0 = ext.optJSONObject("VRM")
        val v1 = ext.optJSONObject("VRMC_vrm")
        val bones = mutableMapOf<String, Int>()
        val blink = mutableListOf<Bind>()
        val joy = mutableListOf<Bind>()
        if (v1 != null) {
            val hb = v1.optJSONObject("humanoid")?.optJSONObject("humanBones")
            hb?.keys()?.forEach { k -> hb.optJSONObject(k)?.let { if (it.has("node")) bones[k] = it.getInt("node") } }
            val preset = v1.optJSONObject("expressions")?.optJSONObject("preset")
            fun v1binds(name: String, into: MutableList<Bind>) {
                val a = preset?.optJSONObject(name)?.optJSONArray("morphTargetBinds") ?: return
                for (i in 0 until a.length()) {
                    val b = a.getJSONObject(i)
                    into += Bind(b.getInt("node"), b.getInt("index"), b.optDouble("weight", 1.0).toFloat())
                }
            }
            v1binds("blink", blink); v1binds("happy", joy)
        } else if (v0 != null) {
            val hb = v0.optJSONObject("humanoid")?.optJSONArray("humanBones")
            if (hb != null) for (i in 0 until hb.length()) {
                val b = hb.getJSONObject(i)
                if (b.has("bone") && b.has("node")) bones[b.getString("bone")] = b.getInt("node")
            }
            // VRM 0.x 는 표정을 '메시 번호'로 적는다. 그 메시를 쓰는 노드를 찾는다
            val meshNodes = mutableMapOf<Int, MutableList<Int>>()
            for (i in 0 until nodes.length()) {
                val m = nodes.getJSONObject(i).optInt("mesh", -1)
                if (m >= 0) meshNodes.getOrPut(m) { mutableListOf() } += i
            }
            val groups = v0.optJSONObject("blendShapeMaster")?.optJSONArray("blendShapeGroups")
            if (groups != null) for (i in 0 until groups.length()) {
                val g = groups.getJSONObject(i)
                val into = when (g.optString("presetName").lowercase()) { "blink" -> blink; "joy" -> joy; else -> continue }
                val binds = g.optJSONArray("binds") ?: continue
                for (j in 0 until binds.length()) {
                    val b = binds.getJSONObject(j)
                    val w = (b.optDouble("weight", 100.0) / 100.0).toFloat()
                    meshNodes[b.optInt("mesh", -1)]?.forEach { n -> into += Bind(n, b.getInt("index"), w) }
                }
            }
        }
        return Rig(v1 == null && v0 != null, bones, blink, joy)
    }

    /** 재질을 '원래 색 그대로'로, 노드 이름을 번호 이름으로, 꼭 필요하다고 적힌 VRM 전용 확장은 뺀다 */
    fun fix(json: JSONObject) {
        val nodes = json.optJSONArray("nodes")
        if (nodes != null) for (i in 0 until nodes.length()) nodes.getJSONObject(i).put("name", nodeName(i))
        val mats = json.optJSONArray("materials")
        if (mats != null) for (i in 0 until mats.length()) {
            val m = mats.getJSONObject(i)
            val ex = m.optJSONObject("extensions") ?: JSONObject().also { m.put("extensions", it) }
            ex.put("KHR_materials_unlit", JSONObject())
        }
        val used = json.optJSONArray("extensionsUsed") ?: JSONArray().also { json.put("extensionsUsed", it) }
        if ((0 until used.length()).none { used.optString(it) == "KHR_materials_unlit" }) used.put("KHR_materials_unlit")
        json.optJSONArray("extensionsRequired")?.let { req ->
            val keep = JSONArray()
            for (i in 0 until req.length()) req.optString(i).takeIf { it.startsWith("KHR_") }?.let { keep.put(it) }
            if (keep.length() == 0) json.remove("extensionsRequired") else json.put("extensionsRequired", keep)
        }
    }

    fun build(json: JSONObject, bin: ByteArray?): ByteArray {
        var j = json.toString().toByteArray(Charsets.UTF_8)
        if (j.size % 4 != 0) j += ByteArray(4 - j.size % 4) { ' '.code.toByte() }
        var b = bin
        if (b != null && b.size % 4 != 0) b += ByteArray(4 - b.size % 4)
        val total = 12 + 8 + j.size + (if (b != null) 8 + b.size else 0)
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(MAGIC).putInt(2).putInt(total)
        out.putInt(j.size).putInt(JSON_CHUNK).put(j)
        if (b != null) out.putInt(b.size).putInt(BIN_CHUNK).put(b)
        return out.array()
    }
}
