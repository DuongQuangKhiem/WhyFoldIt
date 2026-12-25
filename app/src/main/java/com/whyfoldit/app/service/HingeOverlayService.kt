package com.whyfoldit.app.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.RectF
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.core.app.NotificationCompat
import com.whyfoldit.app.MainActivity
import com.whyfoldit.app.R
import com.whyfoldit.app.audio.SoundEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Overlay service.
 *
 * Key design points (fixes for Vivo X Fold 5 / Galaxy Z Fold):
 * 1. Some foldables (Vivo) expose the cover and inner panels as SEPARATE logical displays.
 *    We always pick the display that is currently ON and attach windows through a
 *    display-specific window context, so the effect lands on the inner screen.
 * 2. Display state is polled from DisplayManager (always fresh), not from Service resources.
 * 3. Android 12+ blocks touches passing through opaque full-screen overlays, so the effect
 *    is split into 3 small windows (vertical strip, horizontal strip, ink blob). The rest of
 *    the screen has no overlay window at all, so scrolling/tapping apps works normally.
 */
class HingeOverlayService : Service(), SensorEventListener {

    companion object {
        const val ACTION_START = "com.whyfoldit.app.action.START_OVERLAY"
        const val ACTION_STOP = "com.whyfoldit.app.action.STOP_OVERLAY"

        // 0 = IMMEDIATE, 1 = SNAP_OPEN, 2 = FOLD_TRAP, 3 = DELAYED
        const val EXTRA_TRIGGER_MODE = "trigger_mode"
        const val EXTRA_TARGET_FOLDS = "target_folds"
        const val EXTRA_DELAY_SEC = "delay_sec"
        const val EXTRA_IMPACT_Y = "impact_y"
        const val EXTRA_LINE_RIGHT = "line_right"
        const val EXTRA_INK_SCALE = "ink_scale"

        private const val CHANNEL_ID = "whyfoldit_overlay_channel"
        private const val NOTIF_ID = 1001
        private const val INNER_RATIO = 0.65f

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _statusMessage = MutableStateFlow("Chưa bật")
        val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

        private val _logLines = MutableStateFlow<List<String>>(emptyList())
        val logLines: StateFlow<List<String>> = _logLines.asStateFlow()

        private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

        fun log(msg: String) {
            val line = "${timeFmt.format(Date())}  $msg"
            _logLines.value = (_logLines.value + line).takeLast(14)
        }
    }

    private data class ActiveScreen(val display: Display, val width: Int, val height: Int) {
        val ratio: Float get() = minOf(width, height).toFloat() / maxOf(width, height).coerceAtLeast(1)
        val isInner: Boolean get() = ratio >= INNER_RATIO
    }

    private lateinit var sensorManager: SensorManager
    private lateinit var displayManager: DisplayManager
    private var hingeSensor: Sensor? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var monitorJob: Job? = null

    // Settings
    private var triggerMode = 0
    private var targetFolds = 3
    private var delaySec = 5
    private var impactYRatio = 0.55f
    private var lineToRight = true
    private var inkScale = 1.0f

    // State
    private var isBrokenArmed = false
    private var isTriggerScheduled = false
    private var wasFolded = false
    private var foldCount = 0
    private var currentAngle = -1f
    private var lastScreenKey = ""
    private var seenInner = false

    // Attached windows
    private var attachedWm: WindowManager? = null
    private var attachedDisplayId = -1
    private var attachedSize = Point()
    private var scene: OledScene? = null
    private val attachedViews = mutableListOf<View>()
    private var inkView: SceneView? = null
    private var bleedAnimator: ValueAnimator? = null

    override fun onCreate() {
        super.onCreate()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        hingeSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            log("Người dùng tắt overlay")
            stopSelfCleanly("Đã tắt")
            return START_NOT_STICKY
        }

        triggerMode = intent?.getIntExtra(EXTRA_TRIGGER_MODE, 0) ?: 0
        targetFolds = intent?.getIntExtra(EXTRA_TARGET_FOLDS, 3) ?: 3
        delaySec = intent?.getIntExtra(EXTRA_DELAY_SEC, 5) ?: 5
        impactYRatio = intent?.getFloatExtra(EXTRA_IMPACT_Y, 0.55f) ?: 0.55f
        lineToRight = intent?.getBooleanExtra(EXTRA_LINE_RIGHT, true) ?: true
        inkScale = intent?.getFloatExtra(EXTRA_INK_SCALE, 1.0f) ?: 1.0f

        try {
            startForeground(NOTIF_ID, buildNotification())
        } catch (t: Throwable) {
            log("LỖI startForeground: ${t.javaClass.simpleName} ${t.message}")
            _statusMessage.value = "Lỗi Foreground Service: ${t.message}"
            stopSelf()
            return START_NOT_STICKY
        }

        detachWindows()
        handler.removeCallbacksAndMessages(null)
        monitorJob?.cancel()
        isBrokenArmed = false
        isTriggerScheduled = false
        foldCount = 0
        currentAngle = -1f
        lastScreenKey = ""

        val screen = findActiveScreen()
        seenInner = screen?.isInner == true
        wasFolded = screen?.isInner != true
        _isRunning.value = true

        log("Bật · chế độ=${modeName()} · hinge=${if (hingeSensor != null) "có" else "KHÔNG"}")
        log("Màn hiện tại: ${describe(screen)} · ${describeAllDisplays()}")

        hingeSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }

        monitorJob = serviceScope.launch {
            while (isActive) {
                tick()
                delay(200L)
            }
        }

        when (triggerMode) {
            0 -> arm("Hiện ngay")
            3 -> handler.postDelayed({ if (!isBrokenArmed) arm("Hết giờ hẹn") }, delaySec * 1000L)
        }

        updateStatus()
        return START_STICKY
    }

    // ---------------------------------------------------------------------------------------
    // Display detection
    // ---------------------------------------------------------------------------------------

    @Suppress("DEPRECATION")
    private fun realSize(display: Display): Point {
        val p = Point()
        display.getRealSize(p)
        return p
    }

    private fun findActiveScreen(): ActiveScreen? {
        val candidates = displayManager.displays.filter { d ->
            (d.flags and Display.FLAG_PRESENTATION) == 0 &&
                (d.flags and Display.FLAG_PRIVATE) == 0
        }
        val on = candidates.filter { it.state == Display.STATE_ON || it.state == Display.STATE_VR }
        val pool = on.ifEmpty { candidates }
        if (pool.isEmpty()) return null
        // Prefer the largest panel that is ON (inner screen when unfolded)
        val best = pool.maxByOrNull { val s = realSize(it); s.x.toLong() * s.y.toLong() } ?: return null
        val s = realSize(best)
        return ActiveScreen(best, s.x, s.y)
    }

    private fun describe(s: ActiveScreen?): String =
        if (s == null) "không tìm thấy" else
            "${if (s.isInner) "TRONG" else "NGOÀI"} id=${s.display.displayId} ${s.width}x${s.height}"

    private fun describeAllDisplays(): String =
        displayManager.displays.joinToString(" | ") { d ->
            val s = realSize(d)
            val st = when (d.state) {
                Display.STATE_ON -> "ON"
                Display.STATE_OFF -> "OFF"
                Display.STATE_DOZE -> "DOZE"
                else -> "S${d.state}"
            }
            "#${d.displayId} $st ${s.x}x${s.y}"
        }

    private fun tick() {
        val screen = findActiveScreen() ?: return
        val key = "${screen.display.displayId}:${screen.width}x${screen.height}:${screen.display.state}"
        if (key != lastScreenKey) {
            lastScreenKey = key
            log("Đổi màn → ${describe(screen)}")
            updateStatus()
        }

        if (screen.isInner) seenInner = true
        // Treat as "cover" only on real foldables (seen an inner panel or has a hinge sensor)
        val onCover = !screen.isInner && (seenInner || hingeSensor != null)
        val hingeClosed = currentAngle in 0f..30f

        if (onCover || hingeClosed) {
            // Cover screen: never show the effect here
            if (!wasFolded) {
                wasFolded = true
                log("Đã gập (màn ngoài)")
                updateStatus()
            }
            if (attachedViews.isNotEmpty()) {
                log("Ẩn hiệu ứng khi đóng máy")
                detachWindows()
            }
            return
        }

        // Inner screen is active
        if (isBrokenArmed) {
            val needReattach = attachedViews.isEmpty() ||
                attachedDisplayId != screen.display.displayId ||
                attachedSize.x != screen.width || attachedSize.y != screen.height
            if (needReattach) attachWindows(screen)
            return
        }

        if (triggerMode == 1 && wasFolded && !isTriggerScheduled) {
            scheduleArm("Mở màn trong")
        }
        if (triggerMode == 2 && wasFolded) {
            wasFolded = false
            foldCount += 1
            log("Gập-mở lần $foldCount/$targetFolds")
            updateStatus()
            if (foldCount >= targetFolds && !isTriggerScheduled) scheduleArm("Đủ số lần gập")
        }
    }

    private fun scheduleArm(reason: String) {
        isTriggerScheduled = true
        wasFolded = false
        // Short wait so the inner screen finishes its transition before we draw
        handler.postDelayed({ if (!isBrokenArmed) arm(reason) }, 300L)
    }

    private fun arm(reason: String) {
        isBrokenArmed = true
        log("KÍCH HOẠT ($reason)")
        updateStatus()
        updateNotification()
        val screen = findActiveScreen() ?: return
        val onCover = !screen.isInner && (seenInner || hingeSensor != null)
        if (!onCover) {
            attachWindows(screen, playSound = true)
        } else {
            log("Đang ở màn ngoài · sẽ hiện khi mở máy")
        }
    }

    // ---------------------------------------------------------------------------------------
    // Hinge sensor (secondary signal; some devices don't expose it)
    // ---------------------------------------------------------------------------------------

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_HINGE_ANGLE) return
        val angle = event.values.firstOrNull()?.coerceIn(0f, 180f) ?: return
        val prev = currentAngle
        currentAngle = angle

        if (angle < 100f && !wasFolded) {
            wasFolded = true
            updateStatus()
        }
        if (prev < 0f || (prev < 100f) != (angle < 100f)) {
            log("Góc bản lề: ${angle.toInt()}°")
        }

        if (isBrokenArmed) {
            if (angle < 30f && attachedViews.isNotEmpty()) detachWindows()
            return
        }

        if (triggerMode == 1 && wasFolded && angle >= 120f && !isTriggerScheduled) {
            scheduleArm("Góc ${angle.toInt()}°")
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    // ---------------------------------------------------------------------------------------
    // Window management (3 small windows on the active display)
    // ---------------------------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    private fun attachWindows(screen: ActiveScreen, playSound: Boolean = false) {
        detachWindows()

        val windowContext: Context = try {
            val displayCtx = createDisplayContext(screen.display)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                displayCtx.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            } else displayCtx
        } catch (t: Throwable) {
            log("LỖI tạo context màn #${screen.display.displayId}: ${t.message}")
            this
        }
        val wm = windowContext.getSystemService(WindowManager::class.java)

        val dm = DisplayMetrics().also {
            @Suppress("DEPRECATION")
            screen.display.getRealMetrics(it)
        }
        val newScene = OledScene(
            screenW = screen.width.toFloat(),
            screenH = screen.height.toFloat(),
            impactYRatio = impactYRatio,
            lineToRight = lineToRight,
            inkScale = inkScale,
            density = dm.density,
            oneMmPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_MM, 1f, dm)
        )
        scene = newScene

        val d = dm.density
        val creaseX = newScene.creaseX.toInt()
        val impactY = newScene.impactY.toInt()
        val stripHalf = (14 * d).toInt()
        val hStripHalf = (18 * d).toInt()

        try {
            // 1. Vertical green strip along the hinge (top -> bottom)
            val vView = SceneView(windowContext, newScene, SceneView.Part.VERTICAL)
            wm.addView(vView, overlayParams(creaseX - stripHalf, 0, stripHalf * 2, screen.height, touchable = false))
            vView.origin(creaseX - stripHalf, 0)
            attachedViews += vView

            // 2. Horizontal green/pink strip from the hinge to the screen edge
            val hx = if (lineToRight) creaseX - stripHalf else 0
            val hw = if (lineToRight) screen.width - hx else creaseX + stripHalf
            val hView = SceneView(windowContext, newScene, SceneView.Part.HORIZONTAL)
            wm.addView(hView, overlayParams(hx, impactY - hStripHalf, hw, hStripHalf * 2, touchable = false))
            hView.origin(hx, impactY - hStripHalf)
            attachedViews += hView

            // 3. Solid black ink blob (touchable: tap to bleed 1mm)
            val iView = SceneView(windowContext, newScene, SceneView.Part.INK)
            val r = newScene.inkWindowRect(d)
            wm.addView(iView, overlayParams(r.left.toInt(), r.top.toInt(), r.width().toInt(), r.height().toInt(), touchable = true))
            iView.origin(r.left.toInt(), r.top.toInt())
            iView.setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_DOWN) triggerBleed()
                true
            }
            attachedViews += iView
            inkView = iView

            attachedWm = wm
            attachedDisplayId = screen.display.displayId
            attachedSize = Point(screen.width, screen.height)
            log("Đã vẽ lên màn #${screen.display.displayId} ${screen.width}x${screen.height}")
            updateStatus()
            if (playSound) SoundEngine.playGlassCrack(serviceScope)
        } catch (t: Throwable) {
            log("LỖI addView: ${t.javaClass.simpleName} ${t.message}")
            _statusMessage.value = "Lỗi vẽ overlay: ${t.message}"
            attachedWm = wm
            detachWindows()
        }
    }

    private fun overlayParams(x: Int, y: Int, w: Int, h: Int, touchable: Boolean): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE

        return WindowManager.LayoutParams(
            w.coerceAtLeast(1),
            h.coerceAtLeast(1),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                setFitInsetsTypes(0)
                setFitInsetsSides(0)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun triggerBleed() {
        val sc = scene ?: return
        val start = sc.bleedPx
        val target = (start + sc.oneMmPx).coerceAtMost(sc.oneMmPx * 8f)
        if (target <= start) return
        bleedAnimator?.cancel()
        bleedAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = 1800L
            interpolator = DecelerateInterpolator(2.2f)
            addUpdateListener { a ->
                sc.bleedPx = a.animatedValue as Float
                relayoutInk()
                attachedViews.forEach { it.invalidate() }
            }
            start()
        }
        log("Chạm mực → loang +1mm")
    }

    private fun relayoutInk() {
        val wm = attachedWm ?: return
        val v = inkView ?: return
        val sc = scene ?: return
        val r = sc.inkWindowRect(sc.density)
        try {
            val lp = v.layoutParams as WindowManager.LayoutParams
            lp.x = r.left.toInt()
            lp.y = r.top.toInt()
            lp.width = r.width().toInt()
            lp.height = r.height().toInt()
            wm.updateViewLayout(v, lp)
            v.origin(lp.x, lp.y)
        } catch (_: Throwable) {
        }
    }

    private fun detachWindows() {
        bleedAnimator?.cancel()
        val wm = attachedWm
        attachedViews.forEach { v ->
            try {
                wm?.removeViewImmediate(v)
            } catch (_: Throwable) {
            }
        }
        attachedViews.clear()
        inkView = null
        attachedWm = null
        attachedDisplayId = -1
    }

    // ---------------------------------------------------------------------------------------
    // Lifecycle / notification
    // ---------------------------------------------------------------------------------------

    private fun stopSelfCleanly(status: String) {
        _isRunning.value = false
        _statusMessage.value = status
        monitorJob?.cancel()
        handler.removeCallbacksAndMessages(null)
        sensorManager.unregisterListener(this)
        detachWindows()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        _isRunning.value = false
        monitorJob?.cancel()
        handler.removeCallbacksAndMessages(null)
        sensorManager.unregisterListener(this)
        detachWindows()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun modeName() = when (triggerMode) {
        0 -> "Hiện ngay"
        1 -> "Mở ra là vỡ"
        2 -> "Gập $targetFolds lần"
        else -> "Hẹn giờ ${delaySec}s"
    }

    private fun updateStatus() {
        val screen = findActiveScreen()
        val where = describe(screen)
        _statusMessage.value = when {
            isBrokenArmed && attachedViews.isNotEmpty() -> "ĐANG HIỆN trên màn $where"
            isBrokenArmed -> "Đã kích hoạt · chờ mở màn trong ($where)"
            triggerMode == 1 && wasFolded -> "Đã gập · mở máy ra là vỡ ($where)"
            triggerMode == 1 -> "Hãy gập máy lại rồi mở ra ($where)"
            triggerMode == 2 -> "Gập-mở $foldCount/$targetFolds lần ($where)"
            triggerMode == 3 -> "Đang hẹn giờ ${delaySec}s ($where)"
            else -> where
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "WhyFoldIt Overlay", NotificationManager.IMPORTANCE_LOW)
        channel.description = "Giữ vết mực & sọc OLED trên màn hình"
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun updateNotification() {
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
        } catch (_: Throwable) {
        }
    }

    private fun buildNotification(): Notification {
        val stopPending = PendingIntent.getService(
            this, 0,
            Intent(this, HingeOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openPending = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (isBrokenArmed) "WhyFoldIt · Hiệu ứng đang bật" else "WhyFoldIt · Đang chờ mở máy...")
            .setContentText("Chạm để TẮT")
            .setContentIntent(stopPending)
            .addAction(0, "Tắt", stopPending)
            .addAction(0, "Mở App", openPending)
            .setOngoing(true)
            .build()
    }
}

/** Shared geometry + bleed state for the 3 overlay windows. */
class OledScene(
    val screenW: Float,
    val screenH: Float,
    impactYRatio: Float,
    val lineToRight: Boolean,
    val inkScale: Float,
    val density: Float,
    val oneMmPx: Float
) {
    val creaseX = screenW / 2f
    val impactY = screenH * impactYRatio.coerceIn(0.15f, 0.85f)
    var bleedPx = 0f

    val inkRx get() = 12f * density * inkScale + bleedPx
    val inkRy get() = 23f * density * inkScale + bleedPx * 1.25f

    fun inkWindowRect(d: Float): RectF {
        val padX = inkRx * 1.45f + 4 * d
        val padY = inkRy * 1.45f + 4 * d
        return RectF(creaseX - padX, impactY - padY, creaseX + padX, impactY + padY)
    }
}

/** Draws one part of the scene, in screen coordinates shifted by the window origin. */
@SuppressLint("ViewConstructor")
class SceneView(context: Context, private val scene: OledScene, private val part: Part) : View(context) {

    enum class Part { VERTICAL, HORIZONTAL, INK }

    private var ox = 0f
    private var oy = 0f

    fun origin(x: Int, y: Int) {
        ox = x.toFloat()
        oy = y.toFloat()
        invalidate()
    }

    init {
        // BlurMaskFilter needs software layer
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
        maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL)
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.BLACK
    }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(10, 12, 18)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        canvas.translate(-ox, -oy)
        when (part) {
            Part.VERTICAL -> drawVertical(canvas)
            Part.HORIZONTAL -> drawHorizontal(canvas)
            Part.INK -> drawInk(canvas)
        }
        canvas.restore()
    }

    private fun drawVertical(c: Canvas) {
        val d = scene.density
        val x = scene.creaseX
        glow.color = Color.argb(150, 0, 255, 85)
        glow.strokeWidth = 5.5f * d
        c.drawLine(x, 0f, x, scene.screenH, glow)
        line.color = Color.rgb(20, 255, 95)
        line.strokeWidth = 2f * d
        c.drawLine(x, 0f, x, scene.screenH, line)
        line.color = Color.argb(190, 110, 255, 140)
        line.strokeWidth = 0.8f * d
        c.drawLine(x + 1.8f * d, scene.impactY, x + 1.8f * d, scene.screenH, line)
    }

    private fun drawHorizontal(c: Canvas) {
        val d = scene.density
        val x0 = scene.creaseX
        val x1 = if (scene.lineToRight) scene.screenW else 0f
        val y = scene.impactY
        glow.color = Color.argb(140, 0, 255, 100)
        glow.strokeWidth = 11f * d
        c.drawLine(x0, y, x1, y, glow)

        val offsets = floatArrayOf(-5.2f, -3.4f, -1.6f, 0f, 1.7f, 3.6f, 5.4f)
        val colors = intArrayOf(
            Color.rgb(0, 255, 90),
            Color.rgb(255, 30, 145),
            Color.rgb(18, 255, 105),
            Color.rgb(12, 12, 14),
            Color.rgb(0, 245, 80),
            Color.rgb(255, 55, 195),
            Color.rgb(40, 255, 115)
        )
        val widths = floatArrayOf(1.5f, 1.1f, 1.9f, 1.1f, 1.8f, 1.0f, 1.3f)
        for (i in offsets.indices) {
            line.color = colors[i]
            line.strokeWidth = widths[i] * d
            val yy = y + offsets[i] * d
            c.drawLine(x0, yy, x1, yy, line)
        }
    }

    private fun drawInk(c: Canvas) {
        val d = scene.density
        val cx = scene.creaseX
        val cy = scene.impactY
        val rx = scene.inkRx
        val ry = scene.inkRy
        val path = Path()
        val n = 28
        for (i in 0 until n) {
            val a = (i.toFloat() / n) * 2.0 * PI
            val lobe = 1f + 0.18f * sin(a * 3.0 + 0.4).toFloat() +
                0.11f * cos(a * 5.0 - 0.7).toFloat() +
                0.06f * sin(a * 7.0).toFloat()
            val px = cx + cos(a).toFloat() * rx * lobe
            val py = cy + sin(a).toFloat() * ry * lobe
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        rim.strokeWidth = 1.6f * d
        c.drawPath(path, rim)
        c.drawPath(path, ink)
        c.drawCircle(cx + rx * 0.72f, cy - ry * 0.35f, 3.2f * d * scene.inkScale + scene.bleedPx * 0.25f, ink)
        c.drawCircle(cx - rx * 0.55f, cy + ry * 0.62f, 2.4f * d * scene.inkScale + scene.bleedPx * 0.2f, ink)
    }
}
