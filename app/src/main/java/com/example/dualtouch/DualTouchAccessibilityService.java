package com.example.dualtouch;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.SharedPreferences;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.Display;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.graphics.drawable.GradientDrawable;

public class DualTouchAccessibilityService extends AccessibilityService {
    public static final String PREFS = "dual_touch_settings";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private WindowManager windowManager;

    // At most one Accessibility gesture can be in flight from this service.
    private boolean dispatching = false;
    private boolean loopActive = false;

    private View markerA;
    private View markerB;
    private View pickerPanel;
    private View stopChip;
    private View startChip;
    private WindowManager.LayoutParams markerALayout;
    private WindowManager.LayoutParams markerBLayout;
    private boolean pickerShown = false;
    private boolean stopShown = false;
    private boolean startShown = false;

    // Gesture scheduling is event-driven. There is no 25 ms polling timer.
    private final Runnable dispatchRunnable = new Runnable() {
        @Override public void run() {
            if (prefs == null || !loopActive || !prefs.getBoolean("running", false)) {
                loopActive = false;
                return;
            }
            if (!dispatching) dispatchTwoTouches();
        }
    };

    private final Runnable refreshUiRunnable = new Runnable() {
        @Override public void run() {
            refreshOverlayState();
        }
    };

    private final SharedPreferences.OnSharedPreferenceChangeListener preferenceListener =
            (sharedPreferences, key) -> {
                if ("running".equals(key)) {
                    if (sharedPreferences.getBoolean("running", false)) startGestureLoop();
                    else stopGestureLoop();
                }
                if ("running".equals(key) || "pick_mode".equals(key)
                        || "positions_set".equals(key)) {
                    handler.removeCallbacks(refreshUiRunnable);
                    handler.post(refreshUiRunnable);
                }
            };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs.registerOnSharedPreferenceChangeListener(preferenceListener);
        refreshOverlayState();
        if (prefs.getBoolean("running", false)) startGestureLoop();
    }

    private void refreshOverlayState() {
        if (prefs == null || windowManager == null) return;

        boolean picking = prefs.getBoolean("pick_mode", false);
        if (picking && !pickerShown) showPicker();
        else if (!picking && pickerShown) hidePicker();

        boolean running = prefs.getBoolean("running", false);
        if (running) {
            if (!stopShown) showStopChip();
            if (startShown) hideStartChip();
        } else {
            if (stopShown) hideStopChip();
            if (!startShown && !picking) showStartChip();
            else if (picking && startShown) hideStartChip();
        }
    }

    private void startGestureLoop() {
        if (prefs == null || !prefs.getBoolean("running", false)) return;
        if (loopActive) return;
        loopActive = true;
        handler.removeCallbacks(dispatchRunnable);
        // Dispatch as soon as the current main-loop callback can run.
        handler.post(dispatchRunnable);
    }

    private void stopGestureLoop() {
        loopActive = false;
        handler.removeCallbacks(dispatchRunnable);
        // An in-flight Accessibility gesture cannot be synchronously withdrawn.
        // Its completion callback checks loopActive/running and will not repeat.
    }

    private void dispatchTwoTouches() {
        if (prefs == null || !loopActive || !prefs.getBoolean("running", false)) {
            loopActive = false;
            return;
        }

        final int ax = prefs.getInt("ax", 0);
        final int ay = prefs.getInt("ay", 0);
        final int bx = prefs.getInt("bx", 0);
        final int by = prefs.getInt("by", 0);
        final long hold = Math.max(1L, Math.min(5000L, prefs.getLong("hold", 100L)));
        final long pause = Math.max(0L, Math.min(2000L, prefs.getLong("interval", 250L)));

        Path pathA = new Path();
        pathA.moveTo(ax, ay);
        Path pathB = new Path();
        pathB.moveTo(bx, by);

        // Both touch strokes start at t=0 and have the same duration. Android
        // dispatches them as two pointers in one Accessibility gesture.
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(pathA, 0, hold))
                .addStroke(new GestureDescription.StrokeDescription(pathB, 0, hold))
                .build();

        dispatching = true;
        boolean accepted = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription completed) {
                dispatching = false;
                if (!loopActive || !prefs.getBoolean("running", false)) {
                    loopActive = false;
                    return;
                }

                if (pause == 0L) {
                    // Zero configured pause: request the next pair immediately
                    // after Android confirms the previous gesture has completed.
                    dispatchTwoTouches();
                } else {
                    handler.postDelayed(dispatchRunnable, pause);
                }
            }

            @Override public void onCancelled(GestureDescription cancelled) {
                dispatching = false;
                if (!loopActive || !prefs.getBoolean("running", false)) {
                    loopActive = false;
                    return;
                }
                // Back off after a cancellation to avoid continuously submitting
                // gestures while another app/system gesture is taking priority.
                handler.postDelayed(dispatchRunnable, Math.max(100L, pause));
            }
        }, handler);

        if (!accepted) {
            dispatching = false;
            if (loopActive && prefs.getBoolean("running", false)) {
                handler.postDelayed(dispatchRunnable, Math.max(100L, pause));
            }
        }
    }

    private void showPicker() {
        if (windowManager == null) return;
        try {
            Display display = windowManager.getDefaultDisplay();
            DisplayMetrics realMetrics = new DisplayMetrics();
            display.getRealMetrics(realMetrics);
            int width = realMetrics.widthPixels;
            int height = realMetrics.heightPixels;
            int markerSize = dp(58);
            int cy = Math.max(dp(100), height / 2);
            int centerAX = width / 3;
            int centerBX = (width * 2) / 3;

            markerALayout = markerLayout(centerAX - markerSize / 2, cy - markerSize / 2, markerSize);
            markerBLayout = markerLayout(centerBX - markerSize / 2, cy - markerSize / 2, markerSize);
            markerA = new MarkerView(this, "A", Color.rgb(40, 210, 135));
            markerB = new MarkerView(this, "B", Color.rgb(65, 165, 255));
            attachDrag(markerA, markerALayout);
            attachDrag(markerB, markerBLayout);
            windowManager.addView(markerA, markerALayout);
            windowManager.addView(markerB, markerBLayout);
            pickerPanel = createPickerPanel();
            WindowManager.LayoutParams panelLp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            panelLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            panelLp.y = dp(28);
            panelLp.setTitle("Dual Touch position picker");
            windowManager.addView(pickerPanel, panelLp);
            pickerShown = true;
        } catch (Exception e) {
            prefs.edit().putBoolean("pick_mode", false).apply();
            Toast.makeText(this, "Could not show position markers: " + e.getMessage(), Toast.LENGTH_LONG).show();
            hidePicker();
        }
    }

    private WindowManager.LayoutParams markerLayout(int x, int y, int size) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = x;
        lp.y = y;
        lp.setTitle("Dual Touch draggable marker");
        return lp;
    }

    private void attachDrag(View marker, WindowManager.LayoutParams lp) {
        marker.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private int downX;
            private int downY;

            @Override public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        downX = lp.x;
                        downY = lp.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        DisplayMetrics realMetrics = new DisplayMetrics();
                        windowManager.getDefaultDisplay().getRealMetrics(realMetrics);
                        int width = realMetrics.widthPixels;
                        int height = realMetrics.heightPixels;
                        int maxX = Math.max(0, width - marker.getWidth());
                        int maxY = Math.max(0, height - marker.getHeight());
                        lp.x = Math.max(0, Math.min(maxX, downX + Math.round(event.getRawX() - downRawX)));
                        lp.y = Math.max(0, Math.min(maxY, downY + Math.round(event.getRawY() - downRawY)));
                        try { windowManager.updateViewLayout(marker, lp); } catch (Exception ignored) { }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                }
                return false;
            }
        });
    }

    private View createPickerPanel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(22, 29, 43));
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), Color.rgb(85, 105, 130));
        box.setBackground(bg);

        TextView instruction = new TextView(this);
        instruction.setText("Drag A and B onto the two buttons you want to press together.");
        instruction.setTextColor(Color.WHITE);
        instruction.setTextSize(13);
        box.addView(instruction);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(7), 0, 0);
        Button save = panelButton("Save positions", Color.rgb(43, 194, 130));
        Button cancel = panelButton("Cancel", Color.rgb(70, 82, 101));
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(42), 1);
        half.setMargins(0, 0, dp(5), 0);
        row.addView(save, half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, dp(42), 1);
        half2.setMargins(dp(5), 0, 0, 0);
        row.addView(cancel, half2);
        box.addView(row);
        save.setOnClickListener(v -> saveMarkerPositions());
        cancel.setOnClickListener(v -> {
            prefs.edit().putBoolean("pick_mode", false).apply();
            hidePicker();
        });
        return box;
    }

    private Button panelButton(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(color == Color.rgb(43, 194, 130) ? Color.rgb(8, 28, 20) : Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(9));
        b.setBackground(bg);
        return b;
    }

    private void saveMarkerPositions() {
        if (markerA == null || markerB == null) return;
        int[] a = new int[2];
        int[] b = new int[2];
        markerA.getLocationOnScreen(a);
        markerB.getLocationOnScreen(b);
        int ax = a[0] + markerA.getWidth() / 2;
        int ay = a[1] + markerA.getHeight() / 2;
        int bx = b[0] + markerB.getWidth() / 2;
        int by = b[1] + markerB.getHeight() / 2;
        prefs.edit().putInt("ax", ax).putInt("ay", ay)
                .putInt("bx", bx).putInt("by", by)
                .putBoolean("positions_set", true)
                .putBoolean("pick_mode", false).apply();
        hidePicker();
        Toast.makeText(this, "Positions saved. Return to Dual Touch and press Start.", Toast.LENGTH_LONG).show();
    }

    private void hidePicker() {
        if (windowManager != null) {
            removeWindow(markerA); markerA = null;
            removeWindow(markerB); markerB = null;
            removeWindow(pickerPanel); pickerPanel = null;
        }
        pickerShown = false;
    }

    private void showStartChip() {
        if (windowManager == null) return;
        try {
            TextView chip = new TextView(this);
            chip.setText("START  ▶");
            chip.setTextColor(Color.rgb(8, 32, 22));
            chip.setTextSize(14);
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(16), dp(8), dp(16), dp(8));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.rgb(45, 210, 135));
            bg.setCornerRadius(dp(22));
            chip.setBackground(bg);
            chip.setOnClickListener(v -> {
                if (!prefs.getBoolean("positions_set", false)) {
                    Toast.makeText(this, "Choose and save touch positions in Dual Touch first.", Toast.LENGTH_LONG).show();
                    Intent intent = new Intent(this, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                    return;
                }
                prefs.edit().putBoolean("running", true).apply();
                Toast.makeText(this, "Dual Touch started.", Toast.LENGTH_SHORT).show();
            });
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.RIGHT;
            lp.x = dp(12);
            lp.y = dp(90);
            lp.setTitle("Dual Touch Start control");
            windowManager.addView(chip, lp);
            startChip = chip;
            startShown = true;
        } catch (Exception ignored) {
            startShown = false;
        }
    }

    private void hideStartChip() {
        removeWindow(startChip);
        startChip = null;
        startShown = false;
    }

    private void showStopChip() {
        if (windowManager == null) return;
        try {
            TextView chip = new TextView(this);
            chip.setText("STOP  ■");
            chip.setTextColor(Color.WHITE);
            chip.setTextSize(14);
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(16), dp(8), dp(16), dp(8));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.rgb(190, 48, 55));
            bg.setCornerRadius(dp(22));
            chip.setBackground(bg);
            chip.setOnClickListener(v -> {
                prefs.edit().putBoolean("running", false).apply();
                Toast.makeText(this, "Dual Touch stopped.", Toast.LENGTH_SHORT).show();
            });
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.RIGHT;
            lp.x = dp(12);
            lp.y = dp(90);
            lp.setTitle("Dual Touch Stop control");
            windowManager.addView(chip, lp);
            stopChip = chip;
            stopShown = true;
        } catch (Exception ignored) {
            stopShown = false;
        }
    }

    private void hideStopChip() {
        removeWindow(stopChip);
        stopChip = null;
        stopShown = false;
    }

    private void removeWindow(View view) {
        if (view != null && windowManager != null) {
            try { windowManager.removeView(view); } catch (Exception ignored) { }
        }
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private static class MarkerView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String label;
        private final int color;

        MarkerView(android.content.Context context, String label, int color) {
            super(context);
            this.label = label;
            this.color = color;
            setContentDescription("Drag touch point " + label);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - 3f;
            paint.setColor(0x55000000);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4f);
            canvas.drawCircle(cx, cy, r - 2f, paint);
            canvas.drawLine(cx - r * .65f, cy, cx + r * .65f, cy, paint);
            canvas.drawLine(cx, cy - r * .65f, cx, cy + r * .65f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
            paint.setTextSize(18f);
            paint.setColor(Color.WHITE);
            canvas.drawText(label, cx, cy + 6f, paint);
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() {
        stopGestureLoop();
        if (prefs != null) {
            prefs.edit().putBoolean("running", false).putBoolean("pick_mode", false).apply();
        }
        hidePicker();
        hideStopChip();
        hideStartChip();
    }

    @Override public void onDestroy() {
        stopGestureLoop();
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener);
        handler.removeCallbacksAndMessages(null);
        hidePicker();
        hideStopChip();
        hideStartChip();
        super.onDestroy();
    }
}
