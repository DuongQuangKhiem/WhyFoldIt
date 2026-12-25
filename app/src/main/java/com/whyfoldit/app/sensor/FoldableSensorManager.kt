package com.whyfoldit.app.sensor

import android.app.Activity
import android.content.Context
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class DeviceProfile(
    val displayName: String,
    val innerResHint: String,
    val defaultCreaseWidthDp: Float
) {
    VIVO_X_FOLD_5("Vivo X Fold 5", "8.03\" 2480×2200", 6f),
    VIVO_X_FOLD_6("Vivo X Fold 6", "8.03\" 2480×2200+", 6f),
    GALAXY_Z_FOLD_6("Galaxy Z Fold 6", "7.6\" 2160×1856", 8f),
    GALAXY_Z_FOLD_7("Galaxy Z Fold 7", "8.0\" 2184×1968", 6f),
    GALAXY_Z_FOLD_8("Galaxy Z Fold 8", "8.0\"+ Ultra Thin", 5f),
    GENERIC_FOLDABLE("Android Foldable", "Adaptive", 7f)
}

enum class HingePosture {
    CLOSED,
    HALF_OPENED,
    FLAT
}

data class FoldTelemetry(
    val angleDegrees: Float = 180f,
    val angularVelocity: Float = 0f,
    val accelJerk: Float = 0f,
    val hasHardwareHingeSensor: Boolean = false,
    val isSimulated: Boolean = false,
    val posture: HingePosture = HingePosture.FLAT,
    val isVerticalHinge: Boolean = true,
    val foldBounds: Rect? = null,
    val foldCount: Int = 0,
    val deviceProfile: DeviceProfile = DeviceProfile.GENERIC_FOLDABLE,
    val rawModelName: String = "${Build.MANUFACTURER} ${Build.MODEL}"
)

class FoldableSensorManager(private val context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val hingeSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _telemetry = MutableStateFlow(
        FoldTelemetry(
            hasHardwareHingeSensor = hingeSensor != null,
            isSimulated = hingeSensor == null,
            deviceProfile = detectDeviceProfile()
        )
    )
    val telemetry: StateFlow<FoldTelemetry> = _telemetry.asStateFlow()

    private var windowJob: Job? = null
    private var lastAngle: Float = 180f
    private var lastAngleTimeNs: Long = 0L
    private var lastAccelMag: Float = 9.81f
    private var wasClosedOrHalf = false

    fun start(activity: Activity, scope: CoroutineScope) {
        hingeSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        accelSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }

        windowJob?.cancel()
        windowJob = scope.launch(Dispatchers.Main) {
            WindowInfoTracker.getOrCreate(activity)
                .windowLayoutInfo(activity)
                .collect { layoutInfo ->
                    val feature = layoutInfo.displayFeatures
                        .filterIsInstance<FoldingFeature>()
                        .firstOrNull()

                    _telemetry.update { state ->
                        val posture = when {
                            state.angleDegrees < 20f -> HingePosture.CLOSED
                            feature?.state == FoldingFeature.State.HALF_OPENED -> HingePosture.HALF_OPENED
                            feature?.state == FoldingFeature.State.FLAT -> HingePosture.FLAT
                            state.angleDegrees < 160f -> HingePosture.HALF_OPENED
                            else -> HingePosture.FLAT
                        }
                        state.copy(
                            foldBounds = feature?.bounds,
                            isVerticalHinge = feature?.orientation != FoldingFeature.Orientation.HORIZONTAL,
                            posture = posture
                        )
                    }
                }
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        windowJob?.cancel()
        windowJob = null
    }

    fun setSimulatedMode(enabled: Boolean) {
        _telemetry.update { it.copy(isSimulated = enabled || !it.hasHardwareHingeSensor) }
    }

    fun setSimulatedAngle(angle: Float) {
        val clamped = angle.coerceIn(0f, 180f)
        val nowNs = System.nanoTime()
        updateAngleState(clamped, nowNs)
    }

    fun setDeviceProfile(profile: DeviceProfile) {
        _telemetry.update { it.copy(deviceProfile = profile) }
    }

    fun resetFoldCount() {
        _telemetry.update { it.copy(foldCount = 0) }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_HINGE_ANGLE -> {
                if (!_telemetry.value.isSimulated) {
                    val angle = event.values.firstOrNull()?.coerceIn(0f, 180f) ?: return
                    updateAngleState(angle, event.timestamp)
                }
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val mag = kotlin.math.sqrt(x * x + y * y + z * z)
                val jerk = abs(mag - lastAccelMag)
                lastAccelMag = mag
                _telemetry.update { it.copy(accelJerk = jerk) }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun updateAngleState(angle: Float, timestampNs: Long) {
        val velocity = if (lastAngleTimeNs > 0L && timestampNs > lastAngleTimeNs) {
            val dtSec = (timestampNs - lastAngleTimeNs) / 1_000_000_000f
            if (dtSec > 0.002f) (angle - lastAngle) / dtSec else 0f
        } else 0f

        lastAngle = angle
        lastAngleTimeNs = timestampNs

        var incrementFold = 0
        if (angle < 65f) {
            wasClosedOrHalf = true
        } else if (wasClosedOrHalf && angle > 145f) {
            wasClosedOrHalf = false
            incrementFold = 1
        }

        _telemetry.update { state ->
            val newPosture = when {
                angle < 20f -> HingePosture.CLOSED
                angle < 160f -> HingePosture.HALF_OPENED
                else -> HingePosture.FLAT
            }
            state.copy(
                angleDegrees = angle,
                angularVelocity = velocity,
                posture = newPosture,
                foldCount = state.foldCount + incrementFold
            )
        }
    }

    companion object {
        fun detectDeviceProfile(): DeviceProfile {
            val mfg = Build.MANUFACTURER.lowercase()
            val model = Build.MODEL.uppercase()
            return when {
                mfg.contains("vivo") -> when {
                    model.contains("FOLD 6") || model.contains("FOLD6") || model.contains("V25") -> DeviceProfile.VIVO_X_FOLD_6
                    else -> DeviceProfile.VIVO_X_FOLD_5
                }
                mfg.contains("samsung") -> when {
                    model.contains("F97") || model.contains("FOLD8") || model.contains("FOLD 8") -> DeviceProfile.GALAXY_Z_FOLD_8
                    model.contains("F96") || model.contains("FOLD7") || model.contains("FOLD 7") -> DeviceProfile.GALAXY_Z_FOLD_7
                    else -> DeviceProfile.GALAXY_Z_FOLD_6
                }
                else -> DeviceProfile.GENERIC_FOLDABLE
            }
        }
    }
}
