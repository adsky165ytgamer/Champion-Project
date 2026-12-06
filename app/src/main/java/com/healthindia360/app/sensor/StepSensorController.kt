package com.healthindia360.app.sensor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Honest, gated hardware step-counter hook.
 *
 * Manual entry remains the reliable primary flow. This controller only runs
 * when the `ACTIVITY_RECOGNITION` permission is granted AND a step-counter
 * sensor is present, and it is always surfaced to the UI as **unverified**
 * (sensor readings vary by device/vendor). If either condition fails it reports
 * an honest status and does nothing.
 */
class StepSensorController(
    private val context: Context,
    private val onSteps: (Int) -> Unit
) : SensorEventListener {

    enum class Status {
        /** No step-counter sensor on this device. */
        UNAVAILABLE,
        /** Sensor exists but ACTIVITY_RECOGNITION is not granted. */
        PERMISSION_DENIED,
        /** Listening, but readings are unverified (vendor-dependent). */
        ACTIVE_UNVERIFIED
    }

    private val _status = MutableStateFlow(Status.UNAVAILABLE)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val stepSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    /** TYPE_STEP_COUNTER is cumulative since boot, so the first reading is only a baseline. */
    private var baseline = -1f
    private var running = false

    /** ACTIVITY_RECOGNITION is a runtime permission only on Android 10+ (API 29). */
    fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACTIVITY_RECOGNITION
            ) == PackageManager.PERMISSION_GRANTED

    fun start() {
        if (running) return
        val granted = hasPermission()

        if (stepSensor == null) {
            _status.value = Status.UNAVAILABLE
            return
        }
        if (!granted) {
            _status.value = Status.PERMISSION_DENIED
            return
        }
        sensorManager?.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_NORMAL)
        baseline = -1f
        running = true
        _status.value = Status.ACTIVE_UNVERIFIED
    }

    fun stop() {
        if (!running) return
        sensorManager?.unregisterListener(this)
        running = false
        baseline = -1f
        // Keep the last status so the UI can still show it after stopping.
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
        val total = event.values[0]
        // First reading (or a counter reset after reboot) only sets the baseline;
        // otherwise every launch would log every step taken since boot.
        if (baseline < 0f || total < baseline) {
            baseline = total
            return
        }
        val delta = (total - baseline).toInt()
        if (delta > 0) {
            baseline += delta
            onSteps(delta)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op.
    }
}
