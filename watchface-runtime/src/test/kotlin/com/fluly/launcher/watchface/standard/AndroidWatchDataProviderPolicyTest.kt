package com.fluly.launcher.watchface.standard

import android.os.BatteryManager
import android.hardware.Sensor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidWatchDataProviderPolicyTest {
    @Test fun ambientKeepsStepCountingButUnregistersActiveMotionAndHeartSensors() {
        assertTrue(watchSensorActiveInMode(Sensor.TYPE_STEP_COUNTER, true))
        for (type in listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_HEART_RATE)) {
            assertFalse(watchSensorActiveInMode(type, true))
            assertTrue(watchSensorActiveInMode(type, false))
        }
    }

    @Test
    fun accelerometerIsRegisteredAlongsideGyroscopeForTiltFaces() {
        assertEquals(
            listOf(Sensor.TYPE_GYROSCOPE, Sensor.TYPE_ACCELEROMETER),
            watchMotionSensorTypes(hasGyroscope = true),
        )
        assertEquals(
            listOf(Sensor.TYPE_ACCELEROMETER),
            watchMotionSensorTypes(hasGyroscope = false),
        )
    }

    @Test
    fun unknownFaceTagUsageKeepsEverySensorRegistered() {
        for (type in listOf(
            Sensor.TYPE_HEART_RATE,
            Sensor.TYPE_STEP_COUNTER,
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_MAGNETIC_FIELD,
        )) {
            assertTrue(watchFaceNeedsSensor(type, usage = null))
        }
    }

    @Test
    fun clockOnlyFaceSkipsEverySensorStream() {
        val usage = WatchSensorTagUsage(
            needsHeartRate = false,
            needsSteps = false,
            needsCompass = false,
            needsGyro = false,
        )
        for (type in listOf(
            Sensor.TYPE_HEART_RATE,
            Sensor.TYPE_STEP_COUNTER,
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_MAGNETIC_FIELD,
        )) {
            assertFalse(watchFaceNeedsSensor(type, usage))
        }
    }

    @Test
    fun heartRateOnlyFaceRegistersHeartRateButNoMotionOrCompass() {
        val usage = WatchSensorTagUsage(
            needsHeartRate = true,
            needsSteps = false,
            needsCompass = false,
            needsGyro = false,
        )
        assertTrue(watchFaceNeedsSensor(Sensor.TYPE_HEART_RATE, usage))
        assertFalse(watchFaceNeedsSensor(Sensor.TYPE_STEP_COUNTER, usage))
        assertFalse(watchFaceNeedsSensor(Sensor.TYPE_ACCELEROMETER, usage))
        assertFalse(watchFaceNeedsSensor(Sensor.TYPE_GYROSCOPE, usage))
        assertFalse(watchFaceNeedsSensor(Sensor.TYPE_ROTATION_VECTOR, usage))
    }

    @Test
    fun compassOnlyFaceKeepsTiltFusionAccelerometerOnlyWithoutRotationVector() {
        val usage = WatchSensorTagUsage(
            needsHeartRate = false,
            needsSteps = false,
            needsCompass = true,
            needsGyro = false,
        )
        // 有 ROTATION_VECTOR 时单个传感器就够，加速度计不必陪跑。
        assertFalse(watchFaceNeedsSensor(Sensor.TYPE_ACCELEROMETER, usage, hasRotationVectorSensor = true))
        assertTrue(watchFaceNeedsSensor(Sensor.TYPE_ROTATION_VECTOR, usage, hasRotationVectorSensor = true))
        // 退回磁力计的设备上，headingFromMagnetometer 缺 gravity 直接 null ——
        // 倾角补偿的加速度计必须跟罗盘标签一起上。
        assertTrue(watchFaceNeedsSensor(Sensor.TYPE_ACCELEROMETER, usage, hasRotationVectorSensor = false))
        assertTrue(watchFaceNeedsSensor(Sensor.TYPE_MAGNETIC_FIELD, usage, hasRotationVectorSensor = false))
    }

    @Test
    fun motionFaceKeepsAccelerometerAlongsideGyroscopeButNotCompassOrHeartRate() {
        val usage = WatchSensorTagUsage(
            needsHeartRate = false,
            needsSteps = false,
            needsCompass = false,
            needsGyro = true,
        )
        assertTrue(watchFaceNeedsSensor(Sensor.TYPE_ACCELEROMETER, usage))
        assertTrue(watchFaceNeedsSensor(Sensor.TYPE_GYROSCOPE, usage))
        assertFalse(watchFaceNeedsSensor(Sensor.TYPE_ROTATION_VECTOR, usage))
        assertFalse(watchFaceNeedsSensor(Sensor.TYPE_HEART_RATE, usage))
    }

    @Test
    fun revokedHeartRatePermissionMasksPreviouslyMeasuredValue() {
        assertEquals(72, watchHeartRateValue(hasPermission = true, value = 72))
        assertNull(watchHeartRateValue(hasPermission = false, value = 72))
        assertNull(watchHeartRateValue(hasPermission = false, value = null))
    }

    @Test
    fun pluggedPowerSourcesWinWhenLegacyDevicesReportUnknownBatteryStatus() {
        assertTrue(
            watchChargingState(
                status = BatteryManager.BATTERY_STATUS_UNKNOWN,
                plugged = BatteryManager.BATTERY_PLUGGED_AC,
                previous = null,
            ) == true,
        )
        assertTrue(
            watchChargingState(
                status = BatteryManager.BATTERY_STATUS_UNKNOWN,
                plugged = BatteryManager.BATTERY_PLUGGED_USB,
                previous = false,
            ) == true,
        )
        assertTrue(
            watchChargingState(
                status = BatteryManager.BATTERY_STATUS_FULL,
                plugged = 0,
                previous = false,
            ) == true,
        )
    }

    @Test
    fun explicitDischargingAndUnknownUnpluggedStatesKeepTheirExpectedMeaning() {
        assertFalse(
            watchChargingState(
                status = BatteryManager.BATTERY_STATUS_DISCHARGING,
                plugged = 0,
                previous = true,
            ) == true,
        )
        assertEquals(
            true,
            watchChargingState(
                status = BatteryManager.BATTERY_STATUS_UNKNOWN,
                plugged = 0,
                previous = true,
            ),
        )
        assertNull(
            watchChargingState(
                status = BatteryManager.BATTERY_STATUS_UNKNOWN,
                plugged = 0,
                previous = null,
            ),
        )
    }
}
