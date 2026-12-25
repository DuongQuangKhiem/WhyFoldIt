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
import android.content.res.Configuration
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }

    private lateinit var windowManager: WindowManager
    private lateinit var sensorManager: SensorManager
    private var hingeSensor: Sensor? = null

    private var overlayView: OledOverlayView? = null
    private var inkHotspotView: View? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private var triggerMode = 0
    private var targetFolds = 3
    private var delaySec = 5
    private var impactYRatio = 0.55f
    private var lineToRight = true
    private var inkScale = 1.0f

    private var isBrokenArmed = false       // Trap has fired (screen is "broken")
    private var isOverlayAttached = false   // Currently visible on inner display
    private var isTriggerScheduled = false

    private var lastAngle = -1f
    private var wasFolded = false
    private var foldCount = 0

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        hingeSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        triggerMode = intent?.getIntExtra(EXTRA_TRIGGER_MODE, 0) ?: 0
        targetFolds = intent?.getIntExtra(EXTRA_TARGET_FOLDS, 3) ?: 3
        delaySec = intent?.getIntExtra(EXTRA_DELAY_SEC, 5) ?: 5
        impactYRatio = intent?.getFloatExtra(EXTRA_IMPACT_Y, 0.55f) ?: 0.55f
        lineToRight = intent?.getBooleanExtra(EXTRA_LINE_RIGHT, true) ?: true
        inkScale = intent?.getFloatExtra(EXTRA_INK_SCALE, 1.0f) ?: 1.0f

        startForeground(NOTIF_ID, buildNotification())
        _isRunning.value = true

        // Reset state
        removeOverlayViews()
        isBrokenArmed = false
        isTriggerScheduled = false
        lastAngle = -1f
        wasFolded = false
        foldCount = 0
        handler.removeCallbacksAndMessages(null)

        // Always listen to hinge sensor so we hide overlay on cover screen when folded closed
        hingeSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }

        if (triggerMode == 0) {
            isBrokenArmed = true
            attachOverlayViews(playSound = true)
        } else if (triggerMode == 3) {
            handler.postDelayed({
                if (!isBrokenArmed) {
                    isBrokenArmed = true
                    attachOverlayViews(playSound = true)
                }
            }, delaySec * 1000L)
        }

        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isOverlayAttached) {
            handler.postDelayed({
                updateHotspotPosition()
                overlayView?.invalidate()
            }, 120L)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlayViews(playSound: Boolean) {
        if (isOverlayAttached) return
        isOverlayAttached = true

        val visualView = OledOverlayView(
            context = this,
            impactYRatio = impactYRatio,
            lineToRight = lineToRight,
            inkScale = inkScale
        )

        val visualParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        // Small touch-hotspot ONLY over the black ink blob so tapping it spreads ink by ~1mm
        val hotspot = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_DOWN) {
                    visualView.triggerSlowBleed1mm()
                    updateHotspotPosition(visualView.currentBleedPx())
                }
                false
            }
        }

        val hotspotParams = createHotspotLayoutParams(0f)

        try {
            windowManager.addView(visualView, visualParams)
            windowManager.addView(hotspot, hotspotParams)
            overlayView = visualView
            inkHotspotView = hotspot
            if (playSound) {
                SoundEngine.playGlassCrack(serviceScope)
            }
        } catch (_: Throwable) {
            stopSelfCleanly()
        }
    }

    private fun createHotspotLayoutParams(extraBleedPx: Float): WindowManager.LayoutParams {
        val metrics = resources.displayMetrics
        val density = metrics.density
        val wPx = ((42f * inkScale * density) + extraBleedPx * 2f).toInt().coerceAtLeast(60)
        val hPx = ((64f * inkScale * density) + extraBleedPx * 2f).toInt().coerceAtLeast(80)

        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        val xPos = (screenW * 0.5f - wPx / 2f).toInt()
        val yPos = (screenH * impactYRatio.coerceIn(0.15f, 0.85f) - hPx / 2f).toInt()

        return WindowManager.LayoutParams(
            wPx,
            hPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = xPos
            y = yPos
        }
    }

    private fun updateHotspotPosition(extraBleedPx: Float = overlayView?.currentBleedPx() ?: 0f) {
        val hotspot = inkHotspotView ?: return
        try {
            windowManager.updateViewLayout(hotspot, createHotspotLayoutParams(extraBleedPx))
        } catch (_: Throwable) {
        }
    }

    private fun removeOverlayViews() {
        isOverlayAttached = false
        overlayView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Throwable) {
            }
        }
        inkHotspotView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Throwable) {
            }
        }
        overlayView = null
        inkHotspotView = null
    }

    private fun stopSelfCleanly() {
        _isRunning.value = false
        handler.removeCallbacksAndMessages(null)
        sensorManager.unregisterListener(this)
        removeOverlayViews()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        _isRunning.value = false
        handler.removeCallbacksAndMessages(null)
        sensorManager.unregisterListener(this)
        removeOverlayViews()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_HINGE_ANGLE) return
        val angle = event.values.firstOrNull()?.coerceIn(0f, 180f) ?: return

        val prevAngle = if (lastAngle < 0f) angle else lastAngle
        val isOpening = angle > prevAngle
        lastAngle = angle

        if (angle < 75f) {
            wasFolded = true
        }

        // If already broken, hide when folded shut (< 30°) so it doesn't show on cover screen,
        // and re-attach when unfolded (>= 85°)
        if (isBrokenArmed) {
            if (angle < 30f && isOverlayAttached) {
                removeOverlayViews()
            } else if (angle >= 85f && !isOverlayAttached) {
                handler.postDelayed({
                    if (isBrokenArmed && lastAngle >= 85f && !isOverlayAttached) {
                        attachOverlayViews(playSound = false)
                    }
                }, 260L)
            }
            return
        }

        // Count completed fold cycles (closed/half < 65° -> opened > 140°)
        if (wasFolded && isOpening && angle > 140f && triggerMode == 2) {
            wasFolded = false
            foldCount += 1
            if (foldCount >= targetFolds && !isTriggerScheduled) {
                isTriggerScheduled = true
                handler.postDelayed({
                    isBrokenArmed = true
                    attachOverlayViews(playSound = true)
                }, 260L)
            }
        }

        // Snap Open: ONLY trigger when OPENING (isOpening == true) after being folded (< 75°)
        if (triggerMode == 1 && wasFolded && isOpening && angle >= 115f && !isTriggerScheduled) {
            isTriggerScheduled = true
            wasFolded = false
            handler.postDelayed({
                if (lastAngle >= 100f && !isBrokenArmed) {
                    isBrokenArmed = true
                    attachOverlayViews(playSound = true)
                } else {
                    isTriggerScheduled = false
                }
            }, 280L)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "WhyFoldIt Overlay",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Giữ vết mực đen & sọc OLED hiển thị trên màn hình thật"
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, HingeOverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openIntent = Intent(this, MainActivity::class.java)
        val openPending = PendingIntent.getActivity(
            this, 1, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("WhyFoldIt · Vết mực & sọc OLED đang bật")
            .setContentText("Chạm vào đây để TẮT · Chạm vào vết mực đen để loang thêm")
            .setContentIntent(stopPending)
            .addAction(0, "Tắt Overlay", stopPending)
            .addAction(0, "Mở App", openPending)
            .setOngoing(true)
            .build()
    }
}

/**
 * Realistic OLED damage overlay:
 * - Vertical OLED green driver line from top to bottom along the hinge
 * - Horizontal green lines mixed with pink/magenta dead-pixel lines
 * - 100% opaque solid black OLED ink-bleed blob (no transparency)
 * - Touching the ink blob slowly spreads it outward by ~1mm like real liquid crystal bleed
 */
class OledOverlayView(
    context: Context,
    private val impactYRatio: Float,
    private val lineToRight: Boolean,
    private val inkScale: Float
) : View(context) {

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    private var bleedRadiusPx = 0f
    private var bleedAnimator: ValueAnimator? = null

    fun currentBleedPx(): Float = bleedRadiusPx

    fun triggerSlowBleed1mm() {
        val oneMmPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_MM,
            1.0f,
            resources.displayMetrics
        )
        val start = bleedRadiusPx
        val target = (bleedRadiusPx + oneMmPx).coerceAtMost(oneMmPx * 12f)
        bleedAnimator?.cancel()
        bleedAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = 1750L
            interpolator = DecelerateInterpolator(2.2f)
            addUpdateListener { anim ->
                bleedRadiusPx = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
        maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL)
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }

    private val solidBlackInkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.BLACK // 100% opaque solid black (#FF000000)
    }

    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(12, 16, 24)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val creaseX = w * 0.5f
        val impactY = h * impactYRatio.coerceIn(0.15f, 0.85f)
        val endX = if (lineToRight) w else 0f

        // 1. Vertical OLED Green Line from top to bottom along the hinge
        glowPaint.color = Color.argb(145, 0, 255, 85)
        glowPaint.strokeWidth = 5.5f * density
        canvas.drawLine(creaseX, 0f, creaseX, h, glowPaint)

        linePaint.color = Color.rgb(20, 255, 95)
        linePaint.strokeWidth = 2.0f * density
        canvas.drawLine(creaseX, 0f, creaseX, h, linePaint)

        // Secondary hairline green beside main hinge line
        linePaint.color = Color.argb(180, 110, 255, 140)
        linePaint.strokeWidth = 0.8f * density
        canvas.drawLine(creaseX + 1.8f * density, impactY, creaseX + 1.8f * density, h, linePaint)

        // 2. Horizontal Green OLED lines mixed with Pink/Magenta dead-pixel lines
        val hOffsets = floatArrayOf(-5.2f, -3.4f, -1.6f, 0f, 1.7f, 3.6f, 5.4f)
        val hColors = intArrayOf(
            Color.rgb(0, 255, 90),     // Bright OLED green
            Color.rgb(255, 30, 145),   // Pink/Magenta line
            Color.rgb(18, 255, 105),   // Bright OLED green
            Color.rgb(12, 12, 14),     // Thin dead black gap
            Color.rgb(0, 245, 80),     // Bright OLED green
            Color.rgb(255, 55, 195),   // Pink/Magenta line
            Color.rgb(40, 255, 115)    // Bright OLED green
        )
        val hWidths = floatArrayOf(1.5f, 1.1f, 1.9f, 1.1f, 1.8f, 1.0f, 1.3f)

        // Soft green-magenta horizontal OLED bloom
        glowPaint.color = Color.argb(135, 0, 255, 100)
        glowPaint.strokeWidth = 11f * density
        canvas.drawLine(creaseX, impactY, endX, impactY, glowPaint)

        for (i in hOffsets.indices) {
            val yLine = impactY + hOffsets[i] * density
            linePaint.color = hColors[i]
            linePaint.strokeWidth = hWidths[i] * density
            canvas.drawLine(creaseX, yLine, endX, yLine, linePaint)
        }

        // 3. 100% Opaque Solid Black Ink Bleed Blob ("vết mực loang đen đậm, không mờ, không xuyên thấu")
        val rx = 12f * density * inkScale + bleedRadiusPx
        val ry = 23f * density * inkScale + bleedRadiusPx * 1.25f

        val inkPath = buildOrganicInkPath(creaseX, impactY, rx, ry)
        rimPaint.strokeWidth = 1.6f * density
        canvas.drawPath(inkPath, rimPaint)
        canvas.drawPath(inkPath, solidBlackInkPaint)

        // Small solid black satellite ink bleeds at the edges for realism
        val sat1R = 3.2f * density * inkScale + bleedRadiusPx * 0.25f
        val sat2R = 2.4f * density * inkScale + bleedRadiusPx * 0.20f
        canvas.drawCircle(creaseX + rx * 0.72f, impactY - ry * 0.35f, sat1R, solidBlackInkPaint)
        canvas.drawCircle(creaseX - rx * 0.55f, impactY + ry * 0.62f, sat2R, solidBlackInkPaint)
    }

    private fun buildOrganicInkPath(cx: Float, cy: Float, rx: Float, ry: Float): Path {
        val path = Path()
        val points = 24
        for (i in 0 until points) {
            val angle = (i.toFloat() / points) * 2.0 * PI
            // Deterministic organic lobe distortion so it looks like real liquid crystal bleed
            val lobe = 1.0f +
                0.18f * sin(angle * 3.0 + 0.4).toFloat() +
                0.11f * cos(angle * 5.0 - 0.7).toFloat() +
                0.06f * sin(angle * 7.0).toFloat()
            val px = cx + cos(angle).toFloat() * rx * lobe
            val py = cy + sin(angle).toFloat() * ry * lobe
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        return path
    }
}
