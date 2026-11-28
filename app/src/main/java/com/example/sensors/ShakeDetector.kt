package com.example.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.sqrt

class ShakeDetector(
  context: Context,
  private val onShakeDetected: () -> Unit,
) : SensorEventListener {

  private val sensorManager =
    context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
  private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
  private val mainHandler = Handler(Looper.getMainLooper())

  private var lastShakeTimestampMs = 0L
  private var isListening = false

  fun start(): Boolean {
    val sensor = accelerometer ?: return false
    if (isListening) return true
    val registered =
      sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME) == true
    isListening = registered
    return registered
  }

  fun stop() {
    if (isListening) {
      sensorManager?.unregisterListener(this)
      isListening = false
    } else {
      sensorManager?.unregisterListener(this)
    }
  }

  fun isActive(): Boolean = isListening

  override fun onSensorChanged(event: SensorEvent?) {
    if (event == null || event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
    val x = event.values.getOrNull(0) ?: return
    val y = event.values.getOrNull(1) ?: return
    val z = event.values.getOrNull(2) ?: return

    if (isShakeAcceleration(x, y, z)) {
      val now = SystemClock.elapsedRealtime()
      if (now - lastShakeTimestampMs >= SHAKE_COOLDOWN_MS) {
        lastShakeTimestampMs = now
        if (Looper.myLooper() == Looper.getMainLooper()) {
          onShakeDetected()
        } else {
          mainHandler.post { onShakeDetected() }
        }
      }
    }
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

  companion object {
    private const val SHAKE_THRESHOLD_G = 2.05f
    private const val SHAKE_COOLDOWN_MS = 1100L

    fun computeGForce(x: Float, y: Float, z: Float): Float {
      val gx = x / SensorManager.GRAVITY_EARTH
      val gy = y / SensorManager.GRAVITY_EARTH
      val gz = z / SensorManager.GRAVITY_EARTH
      return sqrt(gx * gx + gy * gy + gz * gz)
    }

    fun isShakeAcceleration(x: Float, y: Float, z: Float): Boolean {
      return computeGForce(x, y, z) >= SHAKE_THRESHOLD_G
    }
  }
}
