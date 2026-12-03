package com.droidbridge.standalone.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.droidbridge.standalone.BuildConfig
import com.droidbridge.standalone.R
import com.droidbridge.standalone.client.DroidBridgeClient
import com.droidbridge.ui.product.mcp.McpListenerState
import com.droidbridge.ui.product.mcp.McpSettingsReplies
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun PilotTools(client: DroidBridgeClient) {
    val scope = rememberCoroutineScope()
    var connection by remember { mutableIntStateOf(0) }
    var endpoint by remember { mutableStateOf("") }
    val context = LocalContext.current
    val sensors = remember(context) { context.getSystemService(SensorManager::class.java) }
    var live by remember { mutableStateOf(false) }
    var near by remember { mutableStateOf<Boolean?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    var simulated by remember { mutableStateOf(false) }

    LifecycleResumeEffect(live, sensors) {
        val sensor = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                val distance = event.values.firstOrNull() ?: return
                if (live && distance.isFinite()) near = distance < event.sensor.maximumRange
            }
        }
        if (live) {
            near = null
            unavailable = sensor == null || runCatching {
                sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            }.getOrDefault(false) == false
        }
        onPauseOrDispose { sensors?.unregisterListener(listener) }
    }

    Column(Modifier.padding(horizontal = 16.dp)) {
        Button(enabled = connection != R.string.pilot_testing, onClick = {
            connection = R.string.pilot_testing
            scope.launch {
                val settings = withTimeoutOrNull(5000) {
                    runCatching { McpSettingsReplies.settings(client.mcpSettings()) }.getOrNull()
                }
                endpoint = settings?.endpoint.orEmpty()
                connection = when {
                    settings == null -> R.string.pilot_missing
                    !settings.enabled -> R.string.pilot_disabled
                    settings.listener != McpListenerState.Running -> R.string.pilot_stopped
                    else -> R.string.pilot_ready
                }
            }
        }) { Text(stringResource(R.string.pilot_test)) }
        if (connection != 0) Text(stringResource(connection, BuildConfig.APPLICATION_ID, endpoint))

        Button(onClick = {
            simulated = false
            near = null
            unavailable = false
            live = !live
        }) { Text(stringResource(if (live) R.string.pilot_stop else R.string.pilot_live)) }
        Button(onClick = {
            live = false
            near = if (simulated) near != true else true
            simulated = true
        }) { Text(stringResource(R.string.pilot_sim)) }
        if (live || simulated) {
            val reading = near
            when {
                live && unavailable -> Text(stringResource(R.string.pilot_no_sensor))
                reading == null -> Text(stringResource(R.string.pilot_wait))
                else -> Text(stringResource(
                    if (reading) R.string.pilot_near else R.string.pilot_far,
                    stringResource(if (simulated) R.string.pilot_mock else R.string.pilot_real),
                ))
            }
        }
    }
}
