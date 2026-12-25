package com.whyfoldit.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.whyfoldit.app.sensor.FoldableSensorManager
import com.whyfoldit.app.ui.screens.BrokenScreenMode
import com.whyfoldit.app.ui.theme.WhyFoldItTheme

class MainActivity : ComponentActivity() {

    private lateinit var sensorManager: FoldableSensorManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        sensorManager = FoldableSensorManager(this)

        setContent {
            WhyFoldItTheme {
                val telemetry by sensorManager.telemetry.collectAsStateWithLifecycle()

                Box(modifier = Modifier.safeDrawingPadding()) {
                    BrokenScreenMode(
                        telemetry = telemetry,
                        onResetFoldCount = { sensorManager.resetFoldCount() },
                        onSimulateAngle = { sensorManager.setSimulatedAngle(it) },
                        onToggleSim = { sensorManager.setSimulatedMode(it) },
                        onSelectProfile = { sensorManager.setDeviceProfile(it) }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        sensorManager.start(this, lifecycleScope)
    }

    override fun onStop() {
        super.onStop()
        sensorManager.stop()
    }
}
