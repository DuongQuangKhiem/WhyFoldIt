package com.whyfoldit.app.service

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
import android.graphics.RadialGradient
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.whyfoldit.app.MainActivity
import com.whyfoldit.app.R
import com.whyfoldit.app.audio.HapticHelper
import com.whyfoldit.app.audio.SoundEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class HingeOverlayService : Service(), SensorEventListener {

    companion object {
        const val ACTION_START = "com.whyfoldit.app.action.START_OVERLAY"
        const val ACTION_STOP = "com.whyfoldit.app.action.STOP_OVERLAY"

        const val EXTRA_TRIGGER_MODE = "trigger_mode"     // 0 = IMMEDIATE, 1 = SNAP_OPEN, 2 = FOLD_TRAP, 3 = DELAYED
        const val EXTRA_SEVERITY = "severity"             // 0 = SAMPLE_L_GLOW, 1 = HAIRLINE, 2 = OLED_INK, 3 = TOTAL_DEATH
        const val EXTRA_TARGET_FOLDS = "target_folds"
        const val EXTRA_DELAY_SEC = "delay_sec"
        const val EXTRA_IMPACT_Y = "impact_y"
        const val EXTRA_LINE_RIGHT = "line_right"

        private const val CHANNEL_ID = "whyfoldit_overlay_channel"
        private const val NOTIF_ID = 1001

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }

    private lateinit var windowManager: WindowManager
    private lateinit var sensorManager: SensorManager
    private var hingeSensor: Sensor? = null
    private var overlayView: OledOverlayView? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private var triggerMode = 0
    private var severity = 0
    private var targetFolds = 3
    private var delaySec = 5
    private var impactYRatio = 0.56f
    private var lineToRight = true

    private var isBrokenShown = false
    private var lastAngle = 180f
    private var lastTimeNs = 0L
    private var wasClosedOrHalf = false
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
        severity = intent?.getIntExtra(EXTRA_SEVERITY, 0) ?: 0
        targetFolds = intent?.getIntExtra(EXTRA_TARGET_FOLDS, 3) ?: 3
        delaySec = intent?.getIntExtra(EXTRA_DELAY_SEC, 5) ?: 5
        impactYRatio = intent?.getFloatExtra(EXTRA_IMPACT_Y, 0.56f) ?: 0.56f
        lineToRight = intent?.getBooleanExtra(EXTRA_LINE_RIGHT, true) ?: true

        startForeground(NOTIF_ID, buildNotification())
        _isRunning.value = true

        // Reset state
        removeOverlayView()
        isBrokenShown = false
        foldCount = 0
        wasClosedOrHalf = false
        handler.removeCallbacksAndMessages(null)

        if (triggerMode == 0) {
            // Immediate overlay
            showBrokenOverlay(playEffect = true)
        } else {
            hingeSensor?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
            if (triggerMode == 3) {
                handler.postDelayed({
                    if (!isBrokenShown) showBrokenOverlay(playEffect = true)
                }, delaySec * 1000L)
            }
        }

        return START_STICKY
    }

    private fun showBrokenOverlay(playEffect: Boolean) {
        if (isBrokenShown) return
        isBrokenShown = true

        val view = OledOverlayView(
            context = this,
            severity = severity,
            impactYRatio = impactYRatio,
            lineToRight = lineToRight
        )

        val params = WindowManager.LayoutParams(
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

        try {
            windowManager.addView(view, params)
            overlayView = view
            if (playEffect) {
                SoundEngine.playGlassCrack(serviceScope)
                HapticHelper.vibrateImpact(this, 160L)
            }
        } catch (_: Throwable) {
            stopSelfCleanly()
        }
    }

    private fun removeOverlayView() {
        overlayView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Throwable) {
            }
        }
        overlayView = null
    }

    private fun stopSelfCleanly() {
        _isRunning.value = false
        handler.removeCallbacksAndMessages(null)
        sensorManager.unregisterListener(this)
        removeOverlayView()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        _isRunning.value = false
        handler.removeCallbacksAndMessages(null)
        sensorManager.unregisterListener(this)
        removeOverlayView()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_HINGE_ANGLE || isBrokenShown) return
        val angle = event.values.firstOrNull()?.coerceIn(0f, 180f) ?: return
        val nowNs = event.timestamp
        val velocity = if (lastTimeNs > 0L && nowNs > lastTimeNs) {
            val dt = (nowNs - lastTimeNs) / 1_000_000_000f
            if (dt > 0.002f) (angle - lastAngle) / dt else 0f
        } else 0f
        lastAngle = angle
        lastTimeNs = nowNs

        if (angle < 65f) {
            wasClosedOrHalf = true
        } else if (wasClosedOrHalf && angle > 145f) {
            wasClosedOrHalf = false
            foldCount += 1
        }

        val triggered = when (triggerMode) {
            1 -> (abs(velocity) > 105f && angle > 110f) || (angle in 135f..180f && abs(velocity) > 40f)
            2 -> foldCount >= targetFolds
            else -> false
        }

        if (triggered) {
            showBrokenOverlay(playEffect = true)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "WhyFoldIt Overlay",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Giữ vết nứt/mực loang hiển thị trên màn hình thật"
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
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
            .setContentTitle("WhyFoldIt · Vết hỏng đang bật trên màn hình")
            .setContentText("Chạm vào đây để TẮT vết nứt & mực loang")
            .setContentIntent(stopPending)
            .addAction(0, "Tắt Overlay", stopPending)
            .addAction(0, "Mở App", openPending)
            .setOngoing(true)
            .build()
    }
}

/**
 * Custom View rendering realistic foldable OLED damage (L-shape glowing white bars + jagged black ink blob)
 * directly over the system UI while allowing all touches to pass through.
 */
class OledOverlayView(
    context: Context,
    private val severity: Int,
    private val impactYRatio: Float,
    private val lineToRight: Boolean
) : View(context) {

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        maskFilter = BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL)
    }

    private val coreLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }

    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(6, 6, 10)
    }

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val creaseX = w * 0.5f
        val impactY = h * impactYRatio.coerceIn(0.15f, 0.85f)

        when (severity) {
            0 -> drawSampleLGlowAndInk(canvas, w, h, creaseX, impactY)
            else -> drawClassicCreaseDamage(canvas, w, h, creaseX, impactY)
        }
    }

    private fun drawSampleLGlowAndInk(
        canvas: Canvas,
        w: Float,
        h: Float,
        creaseX: Float,
        impactY: Float
    ) {
        val endX = if (lineToRight) w else 0f
        val density = resources.displayMetrics.density

        // 1. Vertical glowing white/cream line from impact point to bottom edge along hinge
        glowPaint.color = Color.argb(145, 255, 248, 225)
        glowPaint.strokeWidth = 9f * density
        canvas.drawLine(creaseX, impactY, creaseX, h, glowPaint)

        coreLinePaint.color = Color.rgb(255, 253, 245)
        coreLinePaint.strokeWidth = 2.6f * density
        canvas.drawLine(creaseX, impactY, creaseX, h, coreLinePaint)

        // 2. Horizontal double-white glowing bar shooting across half-screen (matching reference photos)
        val barOffset = 2.5f * density
        glowPaint.color = Color.argb(165, 225, 248, 255)
        glowPaint.strokeWidth = 14f * density
        canvas.drawLine(creaseX, impactY, endX, impactY, glowPaint)

        // Upper bright beam
        coreLinePaint.color = Color.WHITE
        coreLinePaint.strokeWidth = 3.2f * density
        canvas.drawLine(creaseX, impactY - barOffset, endX, impactY - barOffset, coreLinePaint)

        // Subtle dark/gray separator between the double bright streaks
        coreLinePaint.color = Color.argb(170, 90, 95, 110)
        coreLinePaint.strokeWidth = 1.4f * density
        canvas.drawLine(creaseX, impactY, endX, impactY, coreLinePaint)

        // Lower bright beam
        coreLinePaint.color = Color.WHITE
        coreLinePaint.strokeWidth = 3.2f * density
        canvas.drawLine(creaseX, impactY + barOffset, endX, impactY + barOffset, coreLinePaint)

        // 3. Dark purple/gray OLED bruise halo around the impact point
        val haloRadius = 32f * density
        haloPaint.shader = RadialGradient(
            creaseX, impactY, haloRadius,
            intArrayOf(
                Color.argb(230, 10, 10, 16),
                Color.argb(140, 45, 28, 70),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.2f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(creaseX, impactY, haloRadius, haloPaint)

        // 4. Jagged black OLED ink-bleed blob ("vết mực loang đen") right on the hinge
        val rx = 11f * density
        val ry = 22f * density
        val inkPath = Path().apply {
            moveTo(creaseX, impactY - ry)
            lineTo(creaseX + rx * 0.55f, impactY - ry * 0.48f)
            lineTo(creaseX + rx, impactY - ry * 0.1f)
            lineTo(creaseX + rx * 0.85f, impactY + ry * 0.35f)
            lineTo(creaseX + rx * 0.3f, impactY + ry * 0.78f)
            lineTo(creaseX - rx * 0.1f, impactY + ry)
            lineTo(creaseX - rx * 0.65f, impactY + ry * 0.52f)
            lineTo(creaseX - rx * 0.95f, impactY + ry * 0.05f)
            lineTo(creaseX - rx * 0.6f, impactY - ry * 0.55f)
            close()
        }
        canvas.drawPath(inkPath, inkPaint)

        // Tiny glossy inner highlight inside the ink blob
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(75, 160, 175, 200)
        }
        canvas.drawCircle(creaseX + rx * 0.15f, impactY - ry * 0.15f, 2.5f * density, sheenPaint)
    }

    private fun drawClassicCreaseDamage(
        canvas: Canvas,
        w: Float,
        h: Float,
        creaseX: Float,
        impactY: Float
    ) {
        val rnd = Random(42)
        val density = resources.displayMetrics.density

        // Vertical laser lines
        val lineCount = if (severity >= 3) 12 else 4
        for (i in 0 until lineCount) {
            val offset = (rnd.nextFloat() - 0.5f) * 14f * density
            coreLinePaint.color = when (i % 3) {
                0 -> Color.argb(210, 0, 255, 102)
                1 -> Color.argb(190, 255, 0, 170)
                else -> Color.argb(180, 255, 255, 255)
            }
            coreLinePaint.strokeWidth = (0.8f + rnd.nextFloat() * 1.8f) * density
            canvas.drawLine(creaseX + offset, 0f, creaseX + offset, h, coreLinePaint)
        }

        // Ink blobs along crease
        if (severity >= 2) {
            val blobs = if (severity >= 3) 14 else 7
            for (b in 0 until blobs) {
                val cy = h * (0.12f + 0.76f * (b + 0.5f) / blobs)
                val cx = creaseX + (rnd.nextFloat() - 0.5f) * 10f * density
                val r = (18f + rnd.nextFloat() * 34f) * density
                haloPaint.shader = RadialGradient(
                    cx, cy, r * 1.2f,
                    intArrayOf(Color.BLACK, Color.argb(200, 55, 20, 110), Color.TRANSPARENT),
                    floatArrayOf(0.5f, 0.78f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, r * 1.2f, haloPaint)
                canvas.drawCircle(cx, cy, r * 0.72f, inkPaint)
            }
        }

        // Spiderweb cracks
        val crackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(220, 255, 255, 255)
            strokeWidth = 1.4f * density
        }
        for (r in 0 until 12) {
            var px = creaseX
            var py = impactY
            var ang = rnd.nextFloat() * 2f * Math.PI.toFloat()
            val p = Path().apply { moveTo(px, py) }
            for (s in 0 until 6) {
                val step = (20f + rnd.nextFloat() * 45f) * density
                ang += (rnd.nextFloat() - 0.5f) * 0.5f
                px += cos(ang) * step
                py += sin(ang) * step
                p.lineTo(px, py)
            }
            canvas.drawPath(p, crackPaint)
        }
    }
}
