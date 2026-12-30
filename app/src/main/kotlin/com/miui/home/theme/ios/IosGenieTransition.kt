package com.miui.home.theme.ios

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.HardwareBuffer
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.Surface
import android.view.SurfaceControl
import com.miui.home.BuildConfig
import com.miui.home.HomeApplication
import com.miui.home.recents.HomeTransitions
import com.miui.home.recents.WindowCorners
import com.miui.home.recents.WindowPose
import com.miui.home.recents.WindowSample
import com.miui.home.recents.WindowSurface
import java.lang.reflect.Method
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Dedicated display-priority (`Process.THREAD_PRIORITY_DISPLAY`, nice `-4`) 120 Hz GPU renderer
 * for the iOS 27.2 19-spring Genie mesh transition (`IosGenieModel` + 4-cell 8-triangle barycentric
 * AGSL shader matching hyperGenie's `genie_content.cpp`).
 *
 * Key smoothness & zero-flash guarantees:
 * 1. Runs completely off the Compose main thread on a single persistent display-priority thread,
 *    driven directly by `Choreographer` `frameTimeNanos` — zero UI/Glasmio contention.
 * 2. Preserves ALL 19 mesh vertex positions/velocities + host viewport + corner ratio + alpha on
 *    in-place same-task reversals (`retarget`), with zero SurfaceControl teardown or re-capture.
 * 3. `pause()` freezes the current presented frame WITHOUT hiding `meshSurfaceControl`, so
 *    handoffs (`finishOpen`, `handoffToLiveWindow`, `parkReturn`, `finishReturn`) swap atomically
 *    in one transaction or `applyTransactionOnDraw` VSync with zero blank frames.
 */
internal class IosGenieTransition private constructor(
    private val window: SurfaceControl,
    private val screen: Rect,
    private val taskId: Int,
    private val iconRect: GenieRect,
    private val windowRect: GenieRect,
    private val hostMinRect: GenieRect,
    private val meshSurfaceControl: SurfaceControl,
    private val surface: Surface,
    private val renderer: HardwareRenderer,
    private val rootNode: RenderNode,
    private val shader: RuntimeShader,
    private val paint: Paint,
    private var appBitmap: Bitmap,
    private val ownedIconBitmap: Bitmap?,
    private val renderHandler: Handler,
    private val captureHandler: Handler,
    private val mainHandler: Handler,
) {
    private val lock = Any()
    private val animation = GenieAnimation()
    private val hostCx = GenieScalar()
    private val hostCy = GenieScalar()
    private val hostW = GenieScalar()
    private val corner = GenieScalar()
    private val appAlpha = GenieScalar()
    private val aspect = windowRect.height / windowRect.width
    private val contour = FloatArray(18)
    private val shaderMesh = FloatArray(36)

    @Volatile private var targetOffsetX = 0f
    @Volatile private var targetOffsetY = 0f
    @Volatile private var latestSample: WindowSample? = null
    @Volatile private var isRunning = false
    private var released = false
    private var opening = false
    private var speed = 1f
    private var lastFrameNanos = 0L
    private var elapsed = 0.0
    private var activeToken = 0
    private var onEnd: (() -> Unit)? = null
    private var pendingRefresh: Runnable? = null
    private val retiredBitmaps = ArrayList<Bitmap>(2)
    private var iconCornerPx = 0.0
    private var windowCornerPx = 0.0
    private var lastSampleNanos = 0L
    private var lastReportedPose: WindowPose? = null

    val running get() = isRunning

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            var doneCallback: (() -> Unit)? = null
            var doneToken = 0
            synchronized(lock) {
                if (!isRunning || released) return
                if (!surface.isValid || !meshSurfaceControl.isValid) {
                    isRunning = false
                    doneCallback = onEnd
                    doneToken = activeToken
                    onEnd = null
                } else {
                    val dtRaw = if (lastFrameNanos == 0L) 0.0
                        else ((frameTimeNanos - lastFrameNanos).coerceAtLeast(0L) / 1_000_000_000.0) / speed
                    lastFrameNanos = frameTimeNanos
                    if (dtRaw > 0.0) {
                        val dt = dtRaw.coerceAtMost(0.05)
                        advanceLocked(dt)
                        elapsed += dt
                    }
                    val ok = try {
                        drawLocked(frameTimeNanos, waitForPresent = false)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Aborting Genie frame on render error", t)
                        false
                    }
                    updateSampleLocked(frameTimeNanos)
                    if (!ok || isSettledLocked()) {
                        isRunning = false
                        doneCallback = onEnd
                        doneToken = activeToken
                        onEnd = null
                    } else {
                        Choreographer.getInstance().postFrameCallback(this)
                    }
                }
            }
            val callback = doneCallback
            if (callback != null) {
                mainHandler.post {
                    val stillValid = synchronized(lock) { !released && activeToken == doneToken }
                    if (stillValid) callback()
                }
            }
        }
    }

    fun setTargetOffset(dx: Float, dy: Float) {
        targetOffsetX = dx
        targetOffsetY = dy
    }

    fun currentSample(): WindowSample? = latestSample

    fun start(
        tx: SurfaceControl.Transaction,
        initial: WindowSample,
        target: WindowPose,
        opening: Boolean,
        speed: Float,
        complete: () -> Unit,
    ): Boolean {
        val startPose = initial.pose
        val startVel = initial.velocity
        val response = if (opening) IOS_GENIE_OPENING_RESPONSE else IOS_GENIE_CLOSING_RESPONSE
        val params = genieParametersForIcon(iconRect, windowRect)?.copy(response = response) ?: return false
        val startRect = GenieRect(
            startPose.x - startPose.width * 0.5,
            startPose.y - startPose.height * 0.5,
            startPose.width.toDouble(),
            startPose.height.toDouble(),
        )
        val endRect = GenieRect(
            target.x - target.width * 0.5,
            target.y - target.height * 0.5,
            target.width.toDouble(),
            target.height.toDouble(),
        )
        val initialHost = if (opening) hostMinRect else startRect
        val targetHost = if (opening) windowRect else hostMinRect

        val startLatch = CountDownLatch(1)
        val frame0Ok = AtomicBoolean(false)
        val nowNanos = System.nanoTime()
        val startWidthLog: Int
        val targetWidthLog: Int
        synchronized(lock) {
            if (released) return false
            iconCornerPx = if (opening) startPose.corners.topLeft.toDouble() else target.corners.topLeft.toDouble()
            windowCornerPx = if (opening) target.corners.topLeft.toDouble() else startPose.corners.topLeft.toDouble()
            this.opening = opening
            this.speed = speed.coerceAtLeast(0.01f)
            this.onEnd = complete
            this.elapsed = 0.0
            this.lastFrameNanos = 0L
            this.lastSampleNanos = nowNanos
            this.lastReportedPose = startPose
            this.latestSample = initial
            this.activeToken++

            animation.reset(params, minimized = opening)
            animation.retarget(params, minimized = !opening)

            hostCx.value = initialHost.centerX
            hostCx.velocity = if (opening) 0.0 else startVel.x.toDouble()
            hostCx.target = targetHost.centerX
            hostCx.response = response

            hostCy.value = initialHost.centerY
            hostCy.velocity = if (opening) 0.0 else startVel.y.toDouble()
            hostCy.target = targetHost.centerY
            hostCy.response = response

            hostW.value = initialHost.width
            hostW.velocity = if (opening) 0.0 else startVel.width.toDouble()
            hostW.target = targetHost.width
            hostW.response = response
            startWidthLog = hostW.value.toInt()
            targetWidthLog = hostW.target.toInt()

            corner.value = genieCornerRatio(startPose.corners.topLeft.toDouble(), startRect)
            corner.velocity = 0.0
            corner.target = genieCornerRatio(target.corners.topLeft.toDouble(), endRect)
            corner.response = response

            appAlpha.value = startPose.alpha.toDouble().coerceIn(0.0, 1.0)
            appAlpha.velocity = 0.0
            appAlpha.target = if (opening) 1.0 else 0.0
            appAlpha.response = if (opening) 0.14 else 0.36

            isRunning = true
        }

        // Render frame 0 on the display thread before atomically hiding the live leash -> zero flash!
        val posted = renderHandler.post {
            try {
                synchronized(lock) {
                    if (!released && isRunning && surface.isValid && meshSurfaceControl.isValid) {
                        val t0 = System.nanoTime()
                        lastFrameNanos = t0
                        try {
                            if (drawLocked(t0, waitForPresent = true)) {
                                updateSampleLocked(t0)
                                frame0Ok.set(true)
                                if (isRunning) Choreographer.getInstance().postFrameCallback(frameCallback)
                            } else {
                                isRunning = false
                                onEnd = null
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "Frame 0 Genie render failed", t)
                            isRunning = false
                            onEnd = null
                        }
                    } else {
                        isRunning = false
                        onEnd = null
                    }
                }
            } finally {
                startLatch.countDown()
            }
        }
        val ready = posted && try {
            startLatch.await(80L, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!ready || !frame0Ok.get()) {
            pause()
            return false
        }

        tx.setVisibility(meshSurfaceControl, true)
            .setAlpha(meshSurfaceControl, 1f)
            .setPosition(meshSurfaceControl, 0f, 0f)
            .setVisibility(window, true)
            .setAlpha(window, 0f)
            .apply()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "start opening=$opening icon=(${iconRect.left.toInt()},${iconRect.top.toInt()}) hostW=$startWidthLog->$targetWidthLog")
        }

        // Cold-start apps can post their real first buffer 30-70 ms after animation start; refresh
        // `appTex` asynchronously off the UI/render threads so cold opens show live content smoothly.
        if (opening) {
            scheduleColdStartRefresh(delayMs = 55L)
        }
        return true
    }

    private fun scheduleColdStartRefresh(delayMs: Long) {
        val task = Runnable {
            val shouldRefresh = synchronized(lock) { isRunning && !released && opening }
            if (!shouldRefresh || !window.isValid) return@Runnable
            val fresh = captureTaskBitmap(window, screen, taskId = taskId) ?: return@Runnable
            val posted = renderHandler.post {
                synchronized(lock) {
                    if (released || !isRunning || !opening) {
                        try { if (!fresh.isRecycled) fresh.recycle() } catch (_: Throwable) {}
                        return@post
                    }
                    // Defer recycling `old` until after `renderer.destroy()` in `release()` so
                    // any in-flight GPU command buffer referencing it never hits use-after-free.
                    retiredBitmaps.add(appBitmap)
                    appBitmap = fresh
                    val appShader = BitmapShader(fresh, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                        filterMode = BitmapShader.FILTER_MODE_LINEAR
                    }
                    shader.setInputShader("appTex", appShader)
                    shader.setFloatUniform("appSize", fresh.width.toFloat(), fresh.height.toFloat())
                }
            }
            if (!posted) {
                try { if (!fresh.isRecycled) fresh.recycle() } catch (_: Throwable) {}
            }
        }
        synchronized(lock) {
            pendingRefresh?.let { captureHandler.removeCallbacks(it) }
            pendingRefresh = task
        }
        captureHandler.postDelayed(task, delayMs)
    }

    /**
     * Mid-flight reversal on the SAME task: preserves ALL 19 mesh positions & velocities,
     * host viewport positions & velocities, corner ratio + velocity, and alpha + velocity!
     * Zero SurfaceControl teardown, zero re-capture, zero flash!
     */
    fun retarget(opening: Boolean, speed: Float, complete: () -> Unit): Boolean {
        var cancelRefresh: Runnable? = null
        val hostLog: String?
        synchronized(lock) {
            if (released) return false
            val response = if (opening) IOS_GENIE_OPENING_RESPONSE else IOS_GENIE_CLOSING_RESPONSE
            val nextParams = animation.parameters.copy(response = response)
            if (!animation.retarget(nextParams, minimized = !opening)) return false

            val targetHost = if (opening) windowRect else hostMinRect
            hostCx.target = targetHost.centerX
            hostCx.response = response
            hostCy.target = targetHost.centerY
            hostCy.response = response
            hostW.target = targetHost.width
            hostW.response = response

            val endRect = if (opening) windowRect else iconRect
            val endCornerPx = if (opening) windowCornerPx else iconCornerPx
            corner.target = genieCornerRatio(endCornerPx, endRect)
            corner.response = response

            appAlpha.target = if (opening) 1.0 else 0.0
            appAlpha.response = if (opening) 0.14 else 0.36

            if (!opening) {
                cancelRefresh = pendingRefresh
                pendingRefresh = null
            }

            this.opening = opening
            this.speed = speed.coerceAtLeast(0.01f)
            this.onEnd = complete
            this.elapsed = 0.0
            this.activeToken++
            val wasRunning = isRunning
            isRunning = true
            if (!wasRunning) {
                lastFrameNanos = 0L
                renderHandler.post {
                    synchronized(lock) {
                        if (isRunning && !released) {
                            Choreographer.getInstance().postFrameCallback(frameCallback)
                        }
                    }
                }
            }
            hostLog = if (BuildConfig.DEBUG) "retarget opening=$opening hostW=${hostW.value.toInt()}->${hostW.target.toInt()}" else null
        }
        cancelRefresh?.let { captureHandler.removeCallbacks(it) }
        if (hostLog != null) Log.d(TAG, hostLog)
        return true
    }

    /** Stops advancing while keeping the current frame visible until the replacement commits. */
    fun pause() {
        synchronized(lock) {
            isRunning = false
            onEnd = null
            activeToken++
        }
        renderHandler.post {
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
    }

    /** Atomic 1-VSync handoff from Genie mesh back to live window for finger drag takeover (`resumeDrag`). */
    fun handoffToLiveWindow(tx: SurfaceControl.Transaction, geometry: WindowSurface?): WindowSample? {
        pause()
        val sample = latestSample
        val pose = sample?.pose
        if (window.isValid) {
            if (pose != null && geometry != null) {
                geometry.place(tx, window, pose.copy(alpha = 1f))
                tx.setVisibility(window, true)
            } else {
                tx.setScale(window, 1f, 1f)
                    .setPosition(window, screen.left.toFloat(), screen.top.toFloat())
                    .setCrop(window, null)
                    .setAlpha(window, 1f)
                    .setVisibility(window, true)
            }
        }
        if (meshSurfaceControl.isValid) {
            tx.setVisibility(meshSurfaceControl, false)
        }
        tx.apply()
        return sample
    }

    /** Atomic 1-VSync handoff on normal open completion (`mesh -> full-screen live window`). */
    fun finishOpen(tx: SurfaceControl.Transaction) {
        pause()
        if (window.isValid) {
            tx.setScale(window, 1f, 1f)
                .setPosition(window, screen.left.toFloat(), screen.top.toFloat())
                .setCrop(window, null)
                .setAlpha(window, 1f)
                .setVisibility(window, true)
        }
        if (meshSurfaceControl.isValid) {
            tx.setVisibility(meshSurfaceControl, false)
        }
    }

    /**
     * Queues hiding/reparenting into [tx] and destroys GPU resources ONLY AFTER [tx] commits
     * (so `applyOnDraw` handoffs in `parkReturn` / `finishReturn` never drop a frame early).
     */
    fun release(tx: SurfaceControl.Transaction?) {
        val alreadyReleased: Boolean
        val cancelRefresh: Runnable?
        synchronized(lock) {
            alreadyReleased = released
            released = true
            isRunning = false
            onEnd = null
            activeToken++
            cancelRefresh = pendingRefresh
            pendingRefresh = null
        }
        if (alreadyReleased) return
        if (cancelRefresh != null) captureHandler.removeCallbacks(cancelRefresh)
        val destroyed = AtomicBoolean(false)
        lateinit var destroyGpu: Runnable
        destroyGpu = Runnable {
            if (!destroyed.compareAndSet(false, true)) return@Runnable
            renderHandler.removeCallbacks(destroyGpu)
            val cleanup = Runnable {
                try { Choreographer.getInstance().removeFrameCallback(frameCallback) } catch (_: Throwable) {}
                try { rootNode.discardDisplayList() } catch (_: Throwable) {}
                try { renderer.setSurface(null) } catch (_: Throwable) {}
                try { renderer.destroy() } catch (_: Throwable) {}
                try { surface.release() } catch (_: Throwable) {}
                try { meshSurfaceControl.release() } catch (_: Throwable) {}
                synchronized(lock) {
                    try { if (!appBitmap.isRecycled) appBitmap.recycle() } catch (_: Throwable) {}
                    ownedIconBitmap?.let {
                        try { if (!it.isRecycled) it.recycle() } catch (_: Throwable) {}
                    }
                    for (bmp in retiredBitmaps) {
                        try { if (!bmp.isRecycled) bmp.recycle() } catch (_: Throwable) {}
                    }
                    retiredBitmaps.clear()
                }
                activeCount.decrementAndGet()
            }
            if (!renderHandler.post(cleanup)) cleanup.run()
        }
        if (tx != null && meshSurfaceControl.isValid) {
            tx.setVisibility(meshSurfaceControl, false).reparent(meshSurfaceControl, null)
            tx.addTransactionCommittedListener({ it.run() }) { destroyGpu.run() }
            // Safety fallback in case the caller closes tx without applying it.
            renderHandler.postDelayed(destroyGpu, 250L)
        } else {
            destroyGpu.run()
        }
    }

    private fun advanceLocked(dt: Double) {
        val baseHostTargetX = if (opening) windowRect.centerX else hostMinRect.centerX + targetOffsetX
        val baseHostTargetY = if (opening) windowRect.centerY else hostMinRect.centerY + targetOffsetY
        hostCx.target = baseHostTargetX
        hostCy.target = baseHostTargetY
        animation.advance(dt)
        advanceGenieScalar(hostCx, dt, 1.0)
        advanceGenieScalar(hostCy, dt, 1.0)
        advanceGenieScalar(hostW, dt, 1.0)
        advanceGenieScalar(corner, dt, 1.0)
        advanceGenieScalar(appAlpha, dt, 1.0)
    }

    private fun drawLocked(vsyncNanos: Long, waitForPresent: Boolean): Boolean {
        animation.writeContourMesh(contour)
        val curW = hostW.value.coerceAtLeast(2.0)
        val curH = curW * aspect
        val hostLeft = hostCx.value - curW * 0.5
        val hostTop = hostCy.value - curH * 0.5
        val sw = screen.width().toFloat().coerceAtLeast(1f)
        val sh = screen.height().toFloat().coerceAtLeast(1f)

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (i in 0 until 9) {
            val sx = (hostLeft + contour[i * 2].toDouble() * curW).toFloat()
            val sy = (hostTop + contour[i * 2 + 1].toDouble() * curH).toFloat()
            if (sx < minX) minX = sx
            if (sy < minY) minY = sy
            if (sx > maxX) maxX = sx
            if (sy > maxY) maxY = sy
            val base = i * 4
            shaderMesh[base] = sx / sw
            shaderMesh[base + 1] = sy / sh
            shaderMesh[base + 2] = (i % 3) * 0.5f
            shaderMesh[base + 3] = (i / 3) * 0.5f
        }

        val visW = max(1e-3, (contour[4] - contour[0]).toDouble() * curW)
        val visH = max(1e-3, (contour[13] - contour[1]).toDouble() * curH)
        val visAspect = (visH / visW).coerceIn(0.1, 10.0)
        val cornerVal = corner.value.coerceIn(0.0, 0.5 * min(1.0, visAspect))
        val mixAlpha = if (opening) {
            ((appAlpha.value - 0.04) / 0.56).coerceIn(0.0, 1.0).toFloat()
        } else {
            ((appAlpha.value - 0.14) / 0.42).coerceIn(0.0, 1.0).toFloat()
        }

        shader.setFloatUniform("mesh", shaderMesh)
        shader.setFloatUniform("cornerMetric", cornerVal.toFloat(), visAspect.toFloat(), visW.toFloat(), mixAlpha)

        val w = screen.width()
        val h = screen.height()
        val canvas = rootNode.beginRecording(w, h)
        try {
            canvas.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)
            val l = (minX - 4f).coerceIn(0f, sw)
            val t = (minY - 4f).coerceIn(0f, sh)
            val r = (maxX + 4f).coerceIn(0f, sw)
            val b = (maxY + 4f).coerceIn(0f, sh)
            if (r > l && b > t) {
                canvas.drawRect(l, t, r, b, paint)
            }
        } finally {
            rootNode.endRecording()
        }
        val status = renderer.createRenderRequest()
            .setVsyncTime(vsyncNanos)
            .setWaitForPresent(waitForPresent)
            .syncAndDraw()
        return status != HardwareRenderer.SYNC_LOST_SURFACE_REWARD_IF_FOUND
    }

    private fun updateSampleLocked(nowNanos: Long) {
        val curW = hostW.value.coerceAtLeast(2.0)
        val curH = curW * aspect
        val hostLeft = hostCx.value - curW * 0.5
        val hostTop = hostCy.value - curH * 0.5
        var minX = Double.POSITIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (i in 0 until 9) {
            val sx = hostLeft + contour[i * 2].toDouble() * curW
            val sy = hostTop + contour[i * 2 + 1].toDouble() * curH
            if (sx < minX) minX = sx
            if (sy < minY) minY = sy
            if (sx > maxX) maxX = sx
            if (sy > maxY) maxY = sy
        }
        val pw = (maxX - minX).coerceAtLeast(1.0).toFloat()
        val ph = (maxY - minY).coerceAtLeast(1.0).toFloat()
        val radiusPx = (corner.value * pw).coerceIn(0.0, min(pw.toDouble(), ph.toDouble()) * 0.5).toFloat()
        val diag = hypot(pw, ph).coerceAtLeast(1f)
        val ratio = (radiusPx / diag).coerceIn(0f, 0.5f)
        val pose = WindowPose(
            x = ((minX + maxX) * 0.5).toFloat(),
            y = ((minY + maxY) * 0.5).toFloat(),
            width = pw,
            height = ph,
            ratio = ph / pw,
            cornerRatios = WindowCorners(ratio),
            alpha = appAlpha.value.toFloat().coerceIn(0f, 1f),
        )
        val prev = lastReportedPose
        val dt = (nowNanos - lastSampleNanos) / 1_000_000_000f
        val vel = if (prev != null && dt in 0.002f..0.12f) pose.velocity(prev, dt) else WindowPose.ZERO
        lastReportedPose = pose
        lastSampleNanos = nowNanos
        latestSample = WindowSample(pose, 0f, vel)
    }

    private fun isSettledLocked(): Boolean {
        val maxTime = if (opening) 0.52 else 0.72
        if (elapsed >= maxTime) return true
        if (elapsed < 0.14) return false
        val hostSettled = abs(hostCx.value - hostCx.target) < 0.75 && abs(hostCx.velocity) < 12.0 &&
            abs(hostCy.value - hostCy.target) < 0.75 && abs(hostCy.velocity) < 12.0 &&
            abs(hostW.value - hostW.target) < 0.9 && abs(hostW.velocity) < 12.0
        val cornerSettled = abs(corner.value - corner.target) < 1e-3 && abs(corner.velocity) < 0.01
        val alphaSettled = abs(appAlpha.value - appAlpha.target) < 0.015
        return hostSettled && cornerSettled && alphaSettled && animation.settled()
    }

    companion object {
        private const val TAG = "IosGenie"

        private val threadLock = Any()
        private val activeCount = AtomicInteger(0)
        private var renderThread: HandlerThread? = null
        private var renderHandlerRef: Handler? = null
        private var captureThread: HandlerThread? = null
        private var captureHandlerRef: Handler? = null

        private fun ensureRenderHandler(): Handler = synchronized(threadLock) {
            val current = renderThread
            val handler = renderHandlerRef
            if (current != null && current.isAlive && handler != null) return handler
            val thread = HandlerThread("IosGenieRender", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
            Handler(thread.looper).also {
                renderThread = thread
                renderHandlerRef = it
            }
        }

        private fun ensureCaptureHandler(): Handler = synchronized(threadLock) {
            val current = captureThread
            val handler = captureHandlerRef
            if (current != null && current.isAlive && handler != null) return handler
            val thread = HandlerThread("IosGenieCapture", Process.THREAD_PRIORITY_MORE_FAVORABLE).apply { start() }
            Handler(thread.looper).also {
                captureThread = thread
                captureHandlerRef = it
            }
        }

        /** Release background threads when the iOS appearance is disabled and no transition is active. */
        fun releaseThreads() {
            synchronized(threadLock) {
                if (activeCount.get() > 0) return
                renderThread?.quitSafely()
                renderThread = null
                renderHandlerRef = null
                captureThread?.quitSafely()
                captureThread = null
                captureHandlerRef = null
            }
        }

        private val screenCaptureMethods: List<Pair<String, Method>> by lazy {
            val classNames = if (Build.VERSION.SDK_INT >= 37) {
                arrayOf("android.window.ScreenCaptureInternal")
            } else {
                arrayOf("android.window.ScreenCapture", "android.window.ScreenCaptureInternal")
            }
            classNames.mapNotNull { name ->
                runCatching {
                    val cls = Class.forName(name)
                    name to cls.getMethod(
                        "captureLayers",
                        SurfaceControl::class.java,
                        Rect::class.java,
                        java.lang.Float.TYPE,
                    )
                }.getOrNull()
            }
        }

        fun preCapture(window: SurfaceControl, screen: Rect, taskId: Int, onReady: (Bitmap?) -> Unit) {
            if (!window.isValid || screen.isEmpty || screen.height() <= screen.width()) {
                onReady(null)
                return
            }
            val bounds = Rect(screen)
            val posted = ensureCaptureHandler().post {
                val bmp = if (window.isValid) captureTaskBitmap(window, bounds, taskId) else null
                onReady(bmp)
            }
            if (!posted) onReady(null)
        }

        fun create(
            app: HomeApplication,
            pkg: String,
            window: SurfaceControl,
            parent: SurfaceControl,
            screen: Rect,
            iconBounds: Rect,
            target: HomeTransitions.IconTarget?,
            taskId: Int,
            preCaptured: Bitmap? = null,
        ): IosGenieTransition? {
            fun dropPreCaptured(): IosGenieTransition? {
                if (preCaptured != null && !preCaptured.isRecycled) {
                    try { preCaptured.recycle() } catch (_: Throwable) {}
                }
                return null
            }
            if (target?.widget != null || !window.isValid || !parent.isValid || screen.isEmpty) return dropPreCaptured()
            if (screen.height() <= screen.width()) return dropPreCaptured() // Portrait fullscreen only (matching hyperGenie).
            val iconRect = GenieRect(
                iconBounds.left.toDouble(), iconBounds.top.toDouble(),
                iconBounds.width().toDouble(), iconBounds.height().toDouble(),
            )
            val windowRect = GenieRect(0.0, 0.0, screen.width().toDouble(), screen.height().toDouble())
            val hostMin = genieHostViewportForIcon(iconRect, windowRect) ?: return dropPreCaptured()
            val entry = target?.entry ?: app.catalog.value.first(pkg) ?: return dropPreCaptured()
            val cachedIcon = app.apps.cachedIcon(entry, LocalDateTime.now())?.takeIf { !it.isRecycled }
                ?: return dropPreCaptured()
            val ownedIcon = if (cachedIcon.isMutable) {
                cachedIcon.copy(cachedIcon.config ?: Bitmap.Config.ARGB_8888, false) ?: return dropPreCaptured()
            } else null
            val iconBitmap = ownedIcon ?: cachedIcon
            val captured = preCaptured?.takeIf { !it.isRecycled } ?: captureTaskBitmap(window, screen, taskId) ?: run {
                ownedIcon?.let { try { if (!it.isRecycled) it.recycle() } catch (_: Throwable) {} }
                return null
            }
            val rHandler = ensureRenderHandler()
            val cHandler = ensureCaptureHandler()
            var meshSc: SurfaceControl? = null
            var surface: Surface? = null
            var renderer: HardwareRenderer? = null
            val targetRate = (app.getSystemService(DisplayManager::class.java)
                ?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: 120f).coerceAtLeast(120f)
            return runCatching {
                val sc = SurfaceControl.Builder()
                    .setName("IosGenieMesh")
                    .setBufferSize(screen.width(), screen.height())
                    .setFormat(PixelFormat.RGBA_8888)
                    .setHidden(true)
                    .setParent(parent)
                    .build()
                meshSc = sc
                SurfaceControl.Transaction().use { tx ->
                    tx.setLayer(sc, Int.MAX_VALUE)
                    tx.setFrameRate(sc, targetRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                    tx.apply()
                }
                val s = Surface(sc)
                surface = s
                val node = RenderNode("IosGenieMesh").apply {
                    setPosition(0, 0, screen.width(), screen.height())
                }
                val hr = HardwareRenderer().apply {
                    setSurface(s)
                    setOpaque(false)
                    setContentRoot(node)
                }
                renderer = hr
                val appShader = BitmapShader(captured, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    filterMode = BitmapShader.FILTER_MODE_LINEAR
                }
                val iconShader = BitmapShader(iconBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    filterMode = BitmapShader.FILTER_MODE_LINEAR
                }
                val runtime = RuntimeShader(IOS_GENIE_BARYCENTRIC_SHADER).apply {
                    setInputShader("appTex", appShader)
                    setInputShader("iconTex", iconShader)
                    setFloatUniform("screenSize", screen.width().toFloat(), screen.height().toFloat())
                    setFloatUniform("appSize", captured.width.toFloat(), captured.height.toFloat())
                    setFloatUniform("iconSize", iconBitmap.width.toFloat(), iconBitmap.height.toFloat())
                }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    shader = runtime
                }
                activeCount.incrementAndGet()
                IosGenieTransition(
                    window, Rect(screen), taskId, iconRect, windowRect, hostMin,
                    sc, s, hr, node, runtime, paint, captured, ownedIcon,
                    rHandler, cHandler, Handler(Looper.getMainLooper()),
                )
            }.onFailure {
                Log.w(TAG, "Cannot initialize GPU Genie mesh surface", it)
                try { renderer?.destroy() } catch (_: Throwable) {}
                try { surface?.release() } catch (_: Throwable) {}
                try { meshSc?.release() } catch (_: Throwable) {}
                try { if (!captured.isRecycled) captured.recycle() } catch (_: Throwable) {}
                ownedIcon?.let { icon -> try { if (!icon.isRecycled) icon.recycle() } catch (_: Throwable) {} }
            }.getOrNull()
        }

        private fun captureTaskBitmap(window: SurfaceControl, screen: Rect, taskId: Int): Bitmap? {
            val crop = Rect(0, 0, screen.width(), screen.height())
            val scale = 0.5f
            captureViaScreenCapture(window, crop, scale)?.let { return it }
            if (taskId >= 0) captureViaTaskSnapshot(taskId)?.let { return it }
            return null
        }

        private fun captureViaScreenCapture(window: SurfaceControl, crop: Rect, scale: Float): Bitmap? {
            for ((name, method) in screenCaptureMethods) {
                val result = runCatching {
                    val bufferObj = method.invoke(null, window, crop, scale) ?: return@runCatching null
                    extractBitmapFromScreenshotBuffer(bufferObj)
                }.onFailure {
                    if (BuildConfig.DEBUG) Log.d(TAG, "ScreenCapture($name) failed: ${it.message}")
                }.getOrNull()
                if (result != null) return result
            }
            return null
        }

        private fun extractBitmapFromScreenshotBuffer(bufferObj: Any): Bitmap? {
            val cls = bufferObj.javaClass
            val hwBuf = runCatching { cls.getMethod("getHardwareBuffer").invoke(bufferObj) as? HardwareBuffer }.getOrNull()
            val secure = runCatching { cls.getMethod("containsSecureLayers").invoke(bufferObj) as? Boolean }.getOrNull()
            if (secure == true) {
                try { hwBuf?.close() } catch (_: Throwable) {}
                return null
            }
            if (hwBuf != null) {
                val cs = runCatching { cls.getMethod("getColorSpace").invoke(bufferObj) as? ColorSpace }.getOrNull()
                return hwBuf.use { Bitmap.wrapHardwareBuffer(it, cs) }
            }
            return runCatching { cls.getMethod("asBitmap").invoke(bufferObj) as? Bitmap }.getOrNull()
        }

        private fun captureViaTaskSnapshot(taskId: Int): Bitmap? {
            if (Build.VERSION.SDK_INT < 37) return null
            return runCatching {
                val type = Class.forName("android.window.TaskSnapshotManager")
                val instance = type.getMethod("getInstance").invoke(null)
                val snap = type.getMethod("takeTaskSnapshot", Integer.TYPE, java.lang.Boolean.TYPE)
                    .invoke(instance, taskId, true)
                    ?: type.getMethod("getTaskSnapshot", Integer.TYPE, Integer.TYPE).invoke(instance, taskId, 3)
                    ?: return@runCatching null
                try {
                    if (snap.javaClass.getMethod("hasProtectedContent").invoke(snap) == true) null
                    else snap.javaClass.getMethod("wrapToBitmap").invoke(snap) as? Bitmap
                } finally {
                    snap.javaClass.getMethod("closeBuffer").invoke(snap)
                }
            }.getOrNull()
        }
    }
}

// Exact 4-cell 8-triangle barycentric 3x3 mesh shader ported from hyperGenie (`genie_content.cpp`)
// with integrated unstretched square-icon + full-buffer app blending in a single GPU pass.
private const val IOS_GENIE_BARYCENTRIC_SHADER = """
uniform shader appTex;
uniform shader iconTex;
uniform float2 screenSize;
uniform float2 appSize;
uniform float2 iconSize;
uniform float4 mesh[9];
uniform float4 cornerMetric; // (cornerRatio, visibleAspect, visibleWidthPx, appAlpha)

float3 weights(float2 p, float2 a, float2 b, float2 c) {
    float2 e = b - a;
    float2 f = c - a;
    float2 d = p - a;
    float det = e.x * f.y - e.y * f.x;
    if (abs(det) < 1e-8) return float3(-1.0);
    float v = (d.x * f.y - d.y * f.x) / det;
    float w = (e.x * d.y - e.y * d.x) / det;
    return float3(1.0 - v - w, v, w);
}

bool cell(float2 p, float4 a, float4 b, float4 c, float4 d, out float2 uv) {
    float3 w = weights(p, a.xy, b.xy, d.xy);
    if (min(min(w.x, w.y), w.z) >= -0.00005) {
        uv = a.zw * w.x + b.zw * w.y + d.zw * w.z;
        return true;
    }
    w = weights(p, a.xy, d.xy, c.xy);
    if (min(min(w.x, w.y), w.z) >= -0.00005) {
        uv = a.zw * w.x + d.zw * w.y + c.zw * w.z;
        return true;
    }
    return false;
}

half4 sampleIcon(float2 uv, float aspect) {
    float2 local = (uv - float2(0.5)) * float2(1.0, aspect);
    float side = max(0.001, min(1.0, aspect));
    float2 iuv = clamp(local / side + float2(0.5), 0.025, 0.975);
    half4 base = iconTex.eval(iuv * iconSize);
    half4 fill = iconTex.eval(clamp(iuv, 0.12, 0.88) * iconSize);
    return base + fill * (1.0 - base.a);
}

half4 main(float2 pixel) {
    float2 p = pixel / screenSize;
    float2 uv = float2(0.0);
    if (cell(p, mesh[0], mesh[1], mesh[3], mesh[4], uv) ||
        cell(p, mesh[1], mesh[2], mesh[4], mesh[5], uv) ||
        cell(p, mesh[3], mesh[4], mesh[6], mesh[7], uv) ||
        cell(p, mesh[4], mesh[5], mesh[7], mesh[8], uv)) {
        float radius = cornerMetric.x;
        float aspect = cornerMetric.y;
        float2 metric = float2(1.0, aspect);
        float2 edge = abs((uv - float2(0.5)) * metric) - (metric * 0.5 - radius);
        float dist = length(max(edge, float2(0.0))) + min(max(edge.x, edge.y), 0.0) - radius;
        float coverage = clamp(0.5 - dist * cornerMetric.z, 0.0, 1.0);
        if (coverage <= 0.001) return half4(0.0);

        float2 uvc = clamp(uv, float2(0.0), float2(1.0));
        float alpha = cornerMetric.w;
        half4 color;
        if (alpha <= 0.002) {
            color = sampleIcon(uvc, aspect);
        } else {
            half4 ap = appTex.eval(uvc * appSize);
            if (alpha >= 0.998 && ap.a >= 0.995) {
                color = ap;
            } else {
                half4 ic = sampleIcon(uvc, aspect);
                // Guard cold-start transparent buffers: never blend into pitch black when ap.a == 0.
                color = mix(ic, ap, half(alpha) * ap.a);
            }
        }
        return half4(color.rgb * half(coverage), half(coverage));
    }
    return half4(0.0);
}
"""
