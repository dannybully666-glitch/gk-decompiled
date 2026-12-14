package com.example.dualtouch;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.content.SharedPreferences;

public class DualTouchAccessibilityService extends AccessibilityService {
    public static final String PREFS = "dual_touch_settings";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private boolean dispatching = false;
    private boolean loopStarted = false;

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        startLoop();
    }

    private void startLoop() {
        if (loopStarted) return;
        loopStarted = true;
        handler.post(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (prefs == null) prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            if (!prefs.getBoolean("running", false)) {
                handler.postDelayed(this, 150);
                return;
            }
            if (dispatching) return;

            int ax = prefs.getInt("ax", 300);
            int ay = prefs.getInt("ay", 600);
            int bx = prefs.getInt("bx", 780);
            int by = prefs.getInt("by", 600);
            long hold = Math.max(1, prefs.getLong("hold", 80));
            long interval = Math.max(0, prefs.getLong("interval", 250));

            GestureDescription.Builder builder = new GestureDescription.Builder();

            Path first = new Path();
            first.moveTo(ax, ay);
            Path second = new Path();
            second.moveTo(bx, by);

            // Both strokes start at time zero and have identical duration:
            // Android dispatches them as two pointers in one gesture.
            builder.addStroke(new GestureDescription.StrokeDescription(first, 0, hold));
            builder.addStroke(new GestureDescription.StrokeDescription(second, 0, hold));

            dispatching = true;
            boolean accepted = dispatchGesture(builder.build(), new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription gestureDescription) {
                    dispatching = false;
                    if (prefs.getBoolean("running", false)) handler.postDelayed(tick, interval);
                    else handler.post(tick);
                }

                @Override public void onCancelled(GestureDescription gestureDescription) {
                    dispatching = false;
                    if (prefs.getBoolean("running", false)) handler.postDelayed(tick, Math.max(100, interval));
                }
            }, handler);

            if (!accepted) {
                dispatching = false;
                handler.postDelayed(this, Math.max(250, interval));
            }
        }
    };

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() {
        if (prefs != null) prefs.edit().putBoolean("running", false).apply();
        dispatching = false;
    }
    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
