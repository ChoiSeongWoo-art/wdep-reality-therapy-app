package com.sungwoo.wdep

import android.os.Build
import android.view.Choreographer
import android.view.TextureView
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.View
import com.google.android.filament.android.UiHelper
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** 3D 엔진(Filament)을 쓸 수 있는지. 컴퓨터 시험(Robolectric)에서는 못 쓴다 */
object Filament3D {
    val ready: Boolean by lazy {
        if (Build.FINGERPRINT == "robolectric") false
        else runCatching { Utils.init(); true }.getOrDefault(false)
    }
}

/**
 * VRoid 로 만든 정령을 3D 로 그리고 움직인다.
 * - 팔을 T자에서 내려 자연스럽게 서게 하고, 숨 쉬듯 가슴이 오르내리고, 머리를 살짝 기울인다.
 * - 몸 전체가 물 위에 뜬 것처럼 천천히 오르내리고, 가끔 눈을 깜박인다.
 * - cheer() 를 부르면 웃으며 통통 뛴다.
 */
class SpiritRenderer(tv: TextureView) : Choreographer.FrameCallback {
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply { isOpaque = false }
    private val viewer = ModelViewer(tv, Engine.create(), uiHelper, null)
    private val engine get() = viewer.engine
    private val choreographer = Choreographer.getInstance()
    private var running = false

    private class Bone(val inst: Int, val rest: FloatArray)
    private class Morph(val inst: Int, val weights: FloatArray)

    private var root = 0
    private var center = floatArrayOf(0f, 0f, 0f)
    private var baseScale = 1f
    private var flip = false
    private val bones = mutableMapOf<String, Bone>()
    private var armSign = mutableMapOf<String, Float>()
    private val morphs = mutableMapOf<Int, Morph>()
    private var rig: Vrm.Rig? = null

    /** 단계마다 몸 크기 (어릴수록 작게) */
    var stageScale = 1f
    private var startNs = 0L
    private var cheerAt = -100f
    private var nextBlink = 2.5f

    init {
        viewer.view.blendMode = View.BlendMode.TRANSLUCENT
        viewer.renderer.clearOptions = viewer.renderer.clearOptions.apply {
            clear = true
            clearColor = floatArrayOf(0f, 0f, 0f, 0f)
        }
        viewer.scene.skybox = null
    }

    fun load(glb: ByteArray, r: Vrm.Rig) {
        viewer.destroyModel()
        bones.clear(); morphs.clear(); armSign.clear()
        val buf = ByteBuffer.allocateDirect(glb.size).order(ByteOrder.nativeOrder())
        buf.put(glb); buf.flip()
        viewer.loadModelGlb(buf)
        val asset = viewer.asset ?: return
        rig = r
        flip = r.vrm0
        root = asset.root
        val box = asset.boundingBox
        center = box.center.copyOf()
        val he = box.halfExtent
        baseScale = 2f / (2f * max(he[0], max(he[1], he[2])))
        val tm = engine.transformManager
        fun ent(node: Int) = asset.getFirstEntityByName(Vrm.nodeName(node))
        for ((name, node) in r.bones) {
            val e = ent(node)
            if (e == 0 || !tm.hasComponent(e)) continue
            val inst = tm.getInstance(e)
            val m = FloatArray(16); tm.getTransform(inst, m)
            bones[name] = Bone(inst, m)
        }
        // 팔이 몸의 어느 쪽(+X / -X)으로 뻗어 있는지 보고 내리는 방향을 정한다
        for (side in listOf("left", "right")) {
            val up = bones["${side}UpperArm"] ?: continue
            val lo = bones["${side}LowerArm"] ?: bones["${side}Hand"] ?: continue
            val a = FloatArray(16); val b = FloatArray(16)
            tm.getWorldTransform(up.inst, a); tm.getWorldTransform(lo.inst, b)
            armSign[side] = if (b[12] - a[12] >= 0f) -1f else 1f
        }
        val rm = engine.renderableManager
        for (bind in r.blink + r.joy) {
            if (morphs.containsKey(bind.node)) continue
            val e = ent(bind.node)
            if (e == 0 || !rm.hasComponent(e)) continue
            val ri = rm.getInstance(e)
            val n = rm.getMorphTargetCount(ri)
            if (n > 0) morphs[bind.node] = Morph(ri, FloatArray(n))
        }
        startNs = 0L
    }

    fun cheer() { cheerAt = -1f }

    fun start() {
        if (running) return
        running = true
        choreographer.postFrameCallback(this)
    }

    fun stop() {
        running = false
        choreographer.removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        choreographer.postFrameCallback(this)
        if (startNs == 0L) startNs = frameTimeNanos
        val t = (frameTimeNanos - startNs) / 1e9f
        if (cheerAt < 0f) cheerAt = t
        if (viewer.asset != null) pose(t)
        viewer.render(frameTimeNanos)
    }

    private fun pose(t: Float) {
        val tm = engine.transformManager
        val breath = sin(2f * PI.toFloat() * t / 4f)
        val since = t - cheerAt
        val hop = if (since in 0f..1.2f) 0.16f * abs(sin(PI.toFloat() * since / 0.4f)) * exp(-since * 1.6f) else 0f
        val bob = 0.035f * sin(2f * PI.toFloat() * t / 3.4f) + hop

        // 몸 전체: 가운데로 옮기고, 크기를 맞추고, VRM 0.x 는 앞을 보게 돌린다
        val s = baseScale * stageScale
        val a = if (flip) -1f else 1f
        val m = FloatArray(16)
        m[0] = a * s; m[5] = s; m[10] = a * s; m[15] = 1f
        m[12] = -a * s * center[0]
        m[13] = -s * center[1] + bob - 0.05f
        m[14] = -a * s * center[2] - 4f
        tm.setTransform(tm.getInstance(root), m)

        fun turn(name: String, rx: Float, ry: Float, rz: Float) {
            val b = bones[name] ?: return
            tm.setTransform(b.inst, rotated(b.rest, rx, ry, rz))
        }
        val deg = PI.toFloat() / 180f
        for ((side, sign) in armSign) {
            turn("${side}UpperArm", 0f, 0f, sign * (70f + 2f * breath) * deg)
            turn("${side}LowerArm", 0f, 0f, sign * 8f * deg)
        }
        turn("chest", breath * 1.2f * deg, 0f, 0f)
        turn("spine", 0f, 0f, sin(2f * PI.toFloat() * t / 6.5f) * 1.5f * deg)
        turn("head", (sin(2f * PI.toFloat() * t / 5f + 1f) * 2f - (if (hop > 0f) 4f else 0f)) * deg, 0f,
            sin(2f * PI.toFloat() * t / 7f) * 3f * deg)

        // 눈 깜박임과 웃는 얼굴
        val r = rig
        if (r != null && morphs.isNotEmpty()) {
            if (t > nextBlink + 0.18f) nextBlink = t + 2.5f + ((t * 7919f) % 3f)
            val bt = t - nextBlink
            val blink = when {
                bt < 0f -> 0f
                bt < 0.06f -> bt / 0.06f
                bt < 0.18f -> 1f - (bt - 0.06f) / 0.12f
                else -> 0f
            }
            val joy = if (since in 0f..2.5f) (1f - max(0f, since - 1.5f)) else 0f
            morphs.values.forEach { it.weights.fill(0f) }
            for (bnd in r.joy) morphs[bnd.node]?.let { if (bnd.index < it.weights.size) it.weights[bnd.index] = max(it.weights[bnd.index], joy * bnd.weight) }
            // 웃는 동안에는 눈을 감지 않는다 (웃는 눈과 겹치지 않게)
            if (joy <= 0f) for (bnd in r.blink) morphs[bnd.node]?.let { if (bnd.index < it.weights.size) it.weights[bnd.index] = max(it.weights[bnd.index], blink * bnd.weight) }
            val rm = engine.renderableManager
            morphs.values.forEach { rm.setMorphWeights(it.inst, it.weights, 0) }
        }
        viewer.asset?.instance?.animator?.updateBoneMatrices()
    }

    /** 처음 자세(rest)에서 부모 기준으로 X, Y, Z 축 순서로 돌린 자세 (자리는 그대로) */
    private fun rotated(rest: FloatArray, rx: Float, ry: Float, rz: Float): FloatArray {
        val r = mul(mul(rotZ(rz), rotY(ry)), rotX(rx))
        val out = rest.copyOf()
        for (c in 0..2) for (row in 0..2) {
            var v = 0f
            for (k in 0..2) v += r[row * 3 + k] * rest[c * 4 + k]
            out[c * 4 + row] = v
        }
        return out
    }

    private fun rotX(a: Float) = floatArrayOf(1f, 0f, 0f, 0f, cos(a), -sin(a), 0f, sin(a), cos(a))
    private fun rotY(a: Float) = floatArrayOf(cos(a), 0f, sin(a), 0f, 1f, 0f, -sin(a), 0f, cos(a))
    private fun rotZ(a: Float) = floatArrayOf(cos(a), -sin(a), 0f, sin(a), cos(a), 0f, 0f, 0f, 1f)
    private fun mul(a: FloatArray, b: FloatArray) = FloatArray(9) { i ->
        val row = i / 3; val col = i % 3
        a[row * 3] * b[col] + a[row * 3 + 1] * b[3 + col] + a[row * 3 + 2] * b[6 + col]
    }

    @Suppress("unused")
    private val keepEntityManager = EntityManager.get()
}
