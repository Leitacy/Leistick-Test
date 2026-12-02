package com.btproto.android;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Surface;
import android.view.WindowManager;

/**
 * Saf Java donanım jiroskop motoru.
 * Doğrudan HidBluetoothManager.addMouseDelta() besler; WebView ve String maliyeti yoktur.
 */
public class GyroController implements SensorEventListener {

    private final SensorManager sensorManager;
    private final Sensor gyroSensor;
    private final WindowManager windowManager;
    private final HidBluetoothManager hidManager;

    private boolean enabled = false;
    private boolean registered = false;

    private float sensitivity = 14.0f; // Oyun içi akıcı nişan hızı
    private float deadzone = 0.04f;    // rad/s cinsinden titreşim filtresi
    private boolean invertX = false;
    private boolean invertY = false;

    public GyroController(Context context, HidBluetoothManager hidManager) {
        Context app = context.getApplicationContext();
        this.sensorManager = (SensorManager) app.getSystemService(Context.SENSOR_SERVICE);
        this.gyroSensor = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) : null;
        this.windowManager = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
        this.hidManager = hidManager;
    }

    public boolean isAvailable() {
        return gyroSensor != null;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enable) {
        this.enabled = enable;
        if (enable) start();
        else stop();
    }

    public void setSensitivity(float sens) {
        this.sensitivity = Math.max(2f, Math.min(40f, sens));
    }

    public float getSensitivity() {
        return sensitivity;
    }

    public void setDeadzone(float dz) {
        this.deadzone = Math.max(0f, Math.min(0.5f, dz));
    }

    public void setInvert(boolean invX, boolean invY) {
        this.invertX = invX;
        this.invertY = invY;
    }

    public void start() {
        if (!enabled || registered || sensorManager == null || gyroSensor == null) return;
        sensorManager.registerListener(this, gyroSensor, SensorManager.SENSOR_DELAY_GAME);
        registered = true;
    }

    public void stop() {
        if (!registered || sensorManager == null) return;
        sensorManager.unregisterListener(this);
        registered = false;
    }

    @SuppressWarnings("deprecation")
    private int getRotation() {
        if (windowManager == null) return Surface.ROTATION_0;
        try {
            return windowManager.getDefaultDisplay().getRotation();
        } catch (RuntimeException e) {
            return Surface.ROTATION_0;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!enabled || hidManager == null || event.values == null || event.values.length < 3) return;

        // Android rad/s: values[0]=X, values[1]=Y, values[2]=Z
        float gx = event.values[0];
        float gy = event.values[1];
        float gz = event.values[2];

        float yaw;
        float pitch;
        switch (getRotation()) {
            case Surface.ROTATION_90:
                yaw = -gz;
                pitch = -gy;
                break;
            case Surface.ROTATION_270:
                yaw = -gz;
                pitch = gy;
                break;
            default:
                yaw = -gy;
                pitch = -gx;
                break;
        }

        float dx = applyDeadzone(yaw);
        float dy = applyDeadzone(pitch);
        if (dx == 0f && dy == 0f) return;

        if (invertX) dx = -dx;
        if (invertY) dy = -dy;

        hidManager.addMouseDelta(dx * sensitivity, dy * sensitivity);
    }

    private float applyDeadzone(float v) {
        float abs = Math.abs(v);
        if (abs <= deadzone) return 0f;
        return Math.signum(v) * (abs - deadzone);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}
