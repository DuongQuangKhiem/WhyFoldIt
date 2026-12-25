package com.whyfoldit.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.whyfoldit.app.sensor.FoldableSensorManager
import com.whyfoldit.app.ui.screens.AccordionMode
import com.whyfoldit.app.ui.screens.AppMode
import com.whyfoldit.app.ui.screens.BombDefusalMode
import com.whyfoldit.app.ui.screens.BrokenScreenMode
import com.whyfoldit.app.ui.screens.EyeRulerMode
import com.whyfoldit.app.ui.screens.HomeScreen
import com.whyfoldit.app.ui.screens.PeacockMode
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
                var currentMode by remember { mutableStateOf(AppMode.HOME) }

                BackHandler(enabled = currentMode != AppMode.HOME) {
                    currentMode = AppMode.HOME
                }

                Box(modifier = Modifier.safeDrawingPadding()) {
                    when (currentMode) {
                        AppMode.HOME -> HomeScreen(
                            telemetry = telemetry,
                            onSelectMode = { currentMode = it },
                            onToggleSim = { sensorManager.setSimulatedMode(it) },
                            onSimulateAngle = { sensorManager.setSimulatedAngle(it) },
                            onSelectProfile = { sensorManager.setDeviceProfile(it) }
                        )

                        AppMode.BROKEN_SCREEN -> BrokenScreenMode(
                            telemetry = telemetry,
                            onResetFoldCount = { sensorManager.resetFoldCount() },
                            onSimulateAngle = { sensorManager.setSimulatedAngle(it) },
                            onBack = { currentMode = AppMode.HOME }
                        )

                        AppMode.ACCORDION -> AccordionMode(
                            telemetry = telemetry,
                            onSimulateAngle = { sensorManager.setSimulatedAngle(it) },
                            onBack = { currentMode = AppMode.HOME }
                        )

                        AppMode.PEACOCK -> PeacockMode(
                            telemetry = telemetry,
                            onSimulateAngle = { sensorManager.setSimulatedAngle(it) },
                            onBack = { currentMode = AppMode.HOME }
                        )

                        AppMode.BOMB_DEFUSAL -> BombDefusalMode(
                            telemetry = telemetry,
                            onSimulateAngle = { sensorManager.setSimulatedAngle(it) },
                            onBack = { currentMode = AppMode.HOME }
                        )

                        AppMode.EYE_RULER -> EyeRulerMode(
                            telemetry = telemetry,
                            onSimulateAngle = { sensorManager.setSimulatedAngle(it) },
                            onBack = { currentMode = AppMode.HOME }
                        )
                    }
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
