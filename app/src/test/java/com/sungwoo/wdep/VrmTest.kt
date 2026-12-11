package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VrmTest {
    private fun glb(json: JSONObject, bin: ByteArray = ByteArray(8) { it.toByte() }): ByteArray = Vrm.build(json, bin)

    private fun readJson(bytes: ByteArray): JSONObject {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return JSONObject(String(bytes, 20, bb.getInt(12), Charsets.UTF_8))
    }

    private fun nodes(n: Int, meshAt: Int) = JSONArray().also { a ->
        repeat(n) { i -> a.put(JSONObject().put("name", "J_$i").also { if (i == meshAt) it.put("mesh", 0) }) }
    }

    @Test fun vrm0() {
        val json = JSONObject()
            .put("asset", JSONObject().put("version", "2.0"))
            .put("nodes", nodes(4, 3))
            .put("materials", JSONArray().put(JSONObject().put("name", "skin")))
            .put("extensionsUsed", JSONArray().put("VRM"))
            .put("extensionsRequired", JSONArray().put("VRM"))
            .put("extensions", JSONObject().put("VRM", JSONObject()
                .put("humanoid", JSONObject().put("humanBones", JSONArray()
                    .put(JSONObject().put("bone", "leftUpperArm").put("node", 1))
                    .put(JSONObject().put("bone", "head").put("node", 2))))
                .put("blendShapeMaster", JSONObject().put("blendShapeGroups", JSONArray()
                    .put(JSONObject().put("presetName", "Blink").put("binds", JSONArray()
                        .put(JSONObject().put("mesh", 0).put("index", 12).put("weight", 100))))
                    .put(JSONObject().put("presetName", "Joy").put("binds", JSONArray()
                        .put(JSONObject().put("mesh", 0).put("index", 3).put("weight", 50))))))))
        val p = Vrm.prepare(glb(json))
        assertTrue(p.rig.vrm0)
        assertEquals(mapOf("leftUpperArm" to 1, "head" to 2), p.rig.bones)
        assertEquals(listOf(Vrm.Bind(3, 12, 1f)), p.rig.blink)
        assertEquals(listOf(Vrm.Bind(3, 3, 0.5f)), p.rig.joy)
        val out = readJson(p.glb)
        assertEquals("wdepN_2", out.getJSONArray("nodes").getJSONObject(2).getString("name"))
        assertTrue(out.getJSONArray("materials").getJSONObject(0).getJSONObject("extensions").has("KHR_materials_unlit"))
        assertFalse(out.has("extensionsRequired"))
        assertEquals(0, p.glb.size % 4)
        // 장부로 저장했다가 다시 읽어도 같다
        assertEquals(p.rig, Vrm.Rig.from(JSONObject(p.rig.toJson().toString())))
    }

    @Test fun vrm1() {
        val json = JSONObject()
            .put("asset", JSONObject().put("version", "2.0"))
            .put("nodes", nodes(3, 2))
            .put("extensions", JSONObject().put("VRMC_vrm", JSONObject()
                .put("humanoid", JSONObject().put("humanBones", JSONObject()
                    .put("rightUpperArm", JSONObject().put("node", 1))))
                .put("expressions", JSONObject().put("preset", JSONObject()
                    .put("blink", JSONObject().put("morphTargetBinds", JSONArray()
                        .put(JSONObject().put("node", 2).put("index", 7).put("weight", 1.0))))))))
        val p = Vrm.prepare(glb(json))
        assertFalse(p.rig.vrm0)
        assertEquals(mapOf("rightUpperArm" to 1), p.rig.bones)
        assertEquals(listOf(Vrm.Bind(2, 7, 1f)), p.rig.blink)
        // 원래 바이너리 부분은 그대로 남는다
        assertEquals(8, ByteBuffer.wrap(p.glb).order(ByteOrder.LITTLE_ENDIAN).getInt(20 + ByteBuffer.wrap(p.glb).order(ByteOrder.LITTLE_ENDIAN).getInt(12)))
    }

    @Test fun rejectsOtherFiles() {
        assertFalse(Vrm.isGlb("hello world, not a model".toByteArray()))
    }
}
