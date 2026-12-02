package com.btproto.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;

import com.btproto.android.HidBluetoothManager;

import java.util.ArrayList;
import java.util.List;

/**
 * %100 Saf Java, donanım hızlandırmalı ve sıfır gecikmeli Multi-Touch Gamepad yüzeyi.
 */
public class GamepadView extends View {

    public enum ControlType { JOYSTICK_WASD, TOUCHPAD, KEY, MODIFIER, MOUSE_BTN }

    public static class Control {
        public final String id;
        public final String label;
        public final ControlType type;
        public final byte code;
        public final int color;
        public final RectF rect = new RectF();
        public boolean pressed = false;
        public int activePointerId = -1;

        // Joyistik ve Touchpad için geçici durum
        public float knobX, knobY;
        public float lastTouchX, lastTouchY;
        public boolean dirW, dirA, dirS, dirD;

        public Control(String id, String label, ControlType type, byte code, int color) {
            this.id = id;
            this.label = label;
            this.type = type;
            this.code = code;
            this.color = color;
        }
    }

    private final HidBluetoothManager hid;
    private final List<Control> controls = new ArrayList<>();
    private final SparseArray<Control> pointerMap = new SparseArray<>();

    private boolean editMode = false;
    private boolean layoutInitialized = false;
    private float touchSensitivity = 1.6f;

    // Tasarım modu sürükleme
    private Control draggingControl = null;
    private float dragOffsetX, dragOffsetY;

    // Çizim fırçaları (onDraw içinde nesne üretilmez -> 0 GC, 0 takılma)
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public GamepadView(Context context, HidBluetoothManager hid) {
        super(context);
        this.hid = hid;

        bgPaint.setColor(0xFF090E1A);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dp(2));

        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(14));
        textPaint.setFakeBoldText(true);

        subTextPaint.setColor(0xFF94A3B8);
        subTextPaint.setTextAlign(Paint.Align.CENTER);
        subTextPaint.setTextSize(dp(11));

        initDefaultControls();
    }

    private void initDefaultControls() {
        controls.clear();
        controls.add(new Control("joy", "WASD", ControlType.JOYSTICK_WASD, (byte) 0, 0xFF06B6D4));
        controls.add(new Control("cam", "KAMERA / FARE", ControlType.TOUCHPAD, (byte) 0, 0xFF8B5CF6));
        controls.add(new Control("lmb", "ATEŞ", ControlType.MOUSE_BTN, HidBluetoothManager.MOUSE_LEFT, 0xFFF43F5E));
        controls.add(new Control("rmb", "NİŞAN", ControlType.MOUSE_BTN, HidBluetoothManager.MOUSE_RIGHT, 0xFFF59E0B));
        controls.add(new Control("space", "ZIPLA", ControlType.KEY, HidBluetoothManager.KEY_SPACE, 0xFF10B981));
        controls.add(new Control("shift", "KOŞ", ControlType.MODIFIER, HidBluetoothManager.MOD_SHIFT, 0xFF38BDF8));
        controls.add(new Control("e", "E", ControlType.KEY, HidBluetoothManager.KEY_E, 0xFFA855F7));
        controls.add(new Control("esc", "ESC", ControlType.KEY, HidBluetoothManager.KEY_ESC, 0xFF64748B));
    }

    public void setEditMode(boolean edit) {
        this.editMode = edit;
        releaseAllPointers();
        invalidate();
    }

    public boolean isEditMode() {
        return editMode;
    }

    public void setTouchSensitivity(float sens) {
        this.touchSensitivity = Math.max(0.4f, Math.min(5.0f, sens));
    }

    public float getTouchSensitivity() {
        return touchSensitivity;
    }

    public void resetLayout() {
        layoutInitialized = false;
        layoutControls(getWidth(), getHeight());
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (!layoutInitialized && w > 0 && h > 0) {
            layoutControls(w, h);
            layoutInitialized = true;
        }
    }

    private void layoutControls(int w, int h) {
        float m = dp(14);
        boolean landscape = w > h;

        if (landscape) {
            float joySize = Math.min(h * 0.56f, dp(190));
            setRect("joy", m, h - joySize - m, joySize, joySize);
            setRect("shift", m, m, dp(88), dp(54));
            setRect("esc", m + dp(96), m, dp(72), dp(54));

            float camW = w * 0.42f;
            float camH = h * 0.62f;
            setRect("cam", w - camW - m, m, camW, camH);

            float btnW = dp(86);
            float btnH = dp(58);
            float rowY = h - btnH - m;
            setRect("space", w - btnW - m, rowY, btnW, btnH);
            setRect("lmb", w - btnW * 2 - m * 1.5f, rowY, btnW, btnH);
            setRect("rmb", w - btnW * 3 - m * 2f, rowY, btnW, btnH);
            setRect("e", w - btnW * 4 - m * 2.5f, rowY, dp(64), btnH);
        } else {
            float camH = h * 0.36f;
            setRect("cam", m, m, w - m * 2, camH);

            float joySize = Math.min(w * 0.44f, dp(175));
            setRect("joy", m, h - joySize - m, joySize, joySize);

            float btnW = (w - joySize - m * 3.5f) / 2f;
            float btnH = dp(62);
            float rightX = joySize + m * 2f;
            float baseY = h - btnH * 2 - m * 2f;

            setRect("lmb", rightX, baseY, btnW, btnH);
            setRect("rmb", rightX + btnW + m * 0.5f, baseY, btnW, btnH);
            setRect("space", rightX, baseY + btnH + m, btnW, btnH);
            setRect("shift", rightX + btnW + m * 0.5f, baseY + btnH + m, btnW, btnH);
            setRect("e", m, camH + m * 1.8f, dp(72), dp(48));
            setRect("esc", m + dp(82), camH + m * 1.8f, dp(72), dp(48));
        }
    }

    private void setRect(String id, float x, float y, float w, float h) {
        for (Control c : controls) {
            if (c.id.equals(id)) {
                c.rect.set(x, y, x + w, y + h);
                c.knobX = c.rect.centerX();
                c.knobY = c.rect.centerY();
                return;
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawRect(0, 0, getWidth(), getHeight(), bgPaint);

        float r = dp(16);
        for (Control c : controls) {
            if (c.type == ControlType.JOYSTICK_WASD) {
                drawJoystick(canvas, c);
            } else if (c.type == ControlType.TOUCHPAD) {
                drawTouchpad(canvas, c, r);
            } else {
                drawButton(canvas, c, r);
            }
        }
    }

    private void drawButton(Canvas canvas, Control c, float r) {
        fillPaint.setColor(c.pressed ? withAlpha(c.color, 130) : 0xFF131C31);
        canvas.drawRoundRect(c.rect, r, r, fillPaint);

        strokePaint.setColor(editMode ? 0xFF38BDF8 : (c.pressed ? c.color : withAlpha(c.color, 150)));
        canvas.drawRoundRect(c.rect, r, r, strokePaint);

        float textY = c.rect.centerY() - ((textPaint.descent() + textPaint.ascent()) / 2f);
        canvas.drawText(c.label, c.rect.centerX(), textY, textPaint);
    }

    private void drawTouchpad(Canvas canvas, Control c, float r) {
        fillPaint.setColor(c.pressed ? 0xFF1A1533 : 0xFF0E1526);
        canvas.drawRoundRect(c.rect, r, r, fillPaint);

        strokePaint.setColor(editMode ? 0xFF38BDF8 : (c.pressed ? c.color : withAlpha(c.color, 130)));
        canvas.drawRoundRect(c.rect, r, r, strokePaint);

        canvas.drawText(c.label, c.rect.centerX(), c.rect.top + dp(22), subTextPaint);

        if (c.pressed && !editMode) {
            fillPaint.setColor(withAlpha(c.color, 90));
            canvas.drawCircle(c.lastTouchX, c.lastTouchY, dp(22), fillPaint);
            strokePaint.setColor(c.color);
            canvas.drawCircle(c.lastTouchX, c.lastTouchY, dp(22), strokePaint);
        }
    }

    private void drawJoystick(Canvas canvas, Control c) {
        float cx = c.rect.centerX();
        float cy = c.rect.centerY();
        float radius = Math.min(c.rect.width(), c.rect.height()) / 2f - dp(4);

        fillPaint.setColor(0xFF0E1526);
        canvas.drawCircle(cx, cy, radius, fillPaint);

        strokePaint.setColor(editMode ? 0xFF38BDF8 : (c.pressed ? c.color : withAlpha(c.color, 140)));
        canvas.drawCircle(cx, cy, radius, strokePaint);

        // Topuz
        float kx = c.pressed ? c.knobX : cx;
        float ky = c.pressed ? c.knobY : cy;
        float knobR = radius * 0.36f;

        fillPaint.setColor(c.pressed ? c.color : 0xFF334155);
        canvas.drawCircle(kx, ky, knobR, fillPaint);

        float textY = ky - ((textPaint.descent() + textPaint.ascent()) / 2f);
        canvas.drawText("WASD", kx, textY, textPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int idx = event.getActionIndex();
        int pointerId = event.getPointerId(idx);

        if (editMode) {
            return handleEditTouch(event, action, idx);
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                float x = event.getX(idx);
                float y = event.getY(idx);
                Control hit = findControlAt(x, y);
                if (hit != null && hit.activePointerId == -1) {
                    hit.activePointerId = pointerId;
                    hit.pressed = true;
                    pointerMap.put(pointerId, hit);
                    onControlDown(hit, x, y);
                    invalidate();
                }
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                boolean dirty = false;
                int count = event.getPointerCount();
                for (int i = 0; i < count; i++) {
                    int pid = event.getPointerId(i);
                    Control c = pointerMap.get(pid);
                    if (c != null) {
                        onControlMove(c, event.getX(i), event.getY(i));
                        dirty = true;
                    }
                }
                if (dirty) invalidate();
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL: {
                Control c = pointerMap.get(pointerId);
                if (c != null) {
                    pointerMap.remove(pointerId);
                    onControlUp(c);
                    invalidate();
                }
                return true;
            }
        }
        return true;
    }

    private boolean handleEditTouch(MotionEvent event, int action, int idx) {
        float x = event.getX(idx);
        float y = event.getY(idx);
        if (action == MotionEvent.ACTION_DOWN) {
            draggingControl = findControlAt(x, y);
            if (draggingControl != null) {
                dragOffsetX = x - draggingControl.rect.left;
                dragOffsetY = y - draggingControl.rect.top;
            }
        } else if (action == MotionEvent.ACTION_MOVE && draggingControl != null) {
            float w = draggingControl.rect.width();
            float h = draggingControl.rect.height();
            float nx = Math.max(0, Math.min(getWidth() - w, x - dragOffsetX));
            float ny = Math.max(0, Math.min(getHeight() - h, y - dragOffsetY));
            draggingControl.rect.set(nx, ny, nx + w, ny + h);
            draggingControl.knobX = draggingControl.rect.centerX();
            draggingControl.knobY = draggingControl.rect.centerY();
            invalidate();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            draggingControl = null;
        }
        return true;
    }

    private void onControlDown(Control c, float x, float y) {
        switch (c.type) {
            case KEY:
                hid.setKey(c.code, true);
                break;
            case MODIFIER:
                hid.setModifier(c.code, true);
                break;
            case MOUSE_BTN:
                hid.setMouseButton(c.code, true);
                break;
            case TOUCHPAD:
                c.lastTouchX = x;
                c.lastTouchY = y;
                break;
            case JOYSTICK_WASD:
                updateJoystick(c, x, y);
                break;
        }
    }

    private void onControlMove(Control c, float x, float y) {
        if (c.type == ControlType.TOUCHPAD) {
            float dx = (x - c.lastTouchX) * touchSensitivity;
            float dy = (y - c.lastTouchY) * touchSensitivity;
            c.lastTouchX = x;
            c.lastTouchY = y;
            if (dx != 0f || dy != 0f) {
                hid.addMouseDelta(dx, dy);
            }
        } else if (c.type == ControlType.JOYSTICK_WASD) {
            updateJoystick(c, x, y);
        }
    }

    private void onControlUp(Control c) {
        c.activePointerId = -1;
        c.pressed = false;
        switch (c.type) {
            case KEY:
                hid.setKey(c.code, false);
                break;
            case MODIFIER:
                hid.setModifier(c.code, false);
                break;
            case MOUSE_BTN:
                hid.setMouseButton(c.code, false);
                break;
            case JOYSTICK_WASD:
                c.knobX = c.rect.centerX();
                c.knobY = c.rect.centerY();
                applyWasd(c, false, false, false, false);
                break;
            case TOUCHPAD:
                break;
        }
    }

    private void updateJoystick(Control c, float x, float y) {
        float cx = c.rect.centerX();
        float cy = c.rect.centerY();
        float maxR = Math.min(c.rect.width(), c.rect.height()) / 2f - dp(18);
        float dx = x - cx;
        float dy = y - cy;
        float dist = (float) Math.hypot(dx, dy);

        if (dist > maxR && dist > 0f) {
            float scale = maxR / dist;
            dx *= scale;
            dy *= scale;
        }
        c.knobX = cx + dx;
        c.knobY = cy + dy;

        boolean w = false, s = false, a = false, d = false;
        if (dist > maxR * 0.22f) {
            double deg = Math.toDegrees(Math.atan2(dy, dx));
            if (deg >= -22.5 && deg < 22.5) { d = true; }
            else if (deg >= 22.5 && deg < 67.5) { d = true; s = true; }
            else if (deg >= 67.5 && deg < 112.5) { s = true; }
            else if (deg >= 112.5 && deg < 157.5) { s = true; a = true; }
            else if (deg >= 157.5 || deg < -157.5) { a = true; }
            else if (deg >= -157.5 && deg < -112.5) { a = true; w = true; }
            else if (deg >= -112.5 && deg < -67.5) { w = true; }
            else { w = true; d = true; }
        }
        applyWasd(c, w, a, s, d);
    }

    private void applyWasd(Control c, boolean w, boolean a, boolean s, boolean d) {
        if (w != c.dirW) { c.dirW = w; hid.setKey(HidBluetoothManager.KEY_W, w); }
        if (a != c.dirA) { c.dirA = a; hid.setKey(HidBluetoothManager.KEY_A, a); }
        if (s != c.dirS) { c.dirS = s; hid.setKey(HidBluetoothManager.KEY_S, s); }
        if (d != c.dirD) { c.dirD = d; hid.setKey(HidBluetoothManager.KEY_D, d); }
    }

    public void releaseAllPointers() {
        pointerMap.clear();
        for (Control c : controls) {
            if (c.pressed) onControlUp(c);
        }
        hid.releaseAll();
    }

    private Control findControlAt(float x, float y) {
        for (int i = controls.size() - 1; i >= 0; i--) {
            Control c = controls.get(i);
            if (c.rect.contains(x, y)) return c;
        }
        return null;
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }
}
