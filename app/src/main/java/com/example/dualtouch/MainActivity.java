package com.example.dualtouch;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.content.Context;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private TextView permissionStatus;
    private TextView positionsStatus;
    private TextView holdValue;
    private TextView pauseValue;
    private SeekBar holdBar;
    private SeekBar pauseBar;
    private Button pickButton;
    private Button startButton;
    private int holdMs = 100;
    private int pauseMs = 250;

    private final int bg = Color.rgb(13, 18, 29);
    private final int panel = Color.rgb(25, 33, 48);
    private final int text = Color.rgb(245, 247, 250);
    private final int muted = Color.rgb(177, 188, 204);
    private final int accent = Color.rgb(73, 201, 145);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(DualTouchAccessibilityService.PREFS, MODE_PRIVATE);
        holdMs = Math.max(1, Math.min(5000, (int) prefs.getLong("hold", 100)));
        pauseMs = Math.max(0, Math.min(2000, (int) prefs.getLong("interval", 250)));
        buildScreen();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(28));
        root.setBackgroundColor(bg);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("DUAL TOUCH");
        title.setTextColor(text);
        title.setTextSize(26);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Tap two places together, automatically.");
        subtitle.setTextColor(muted);
        subtitle.setTextSize(14);
        subtitle.setPadding(0, dp(5), 0, dp(18));
        root.addView(subtitle);

        // Step 1: permissions
        LinearLayout permissionCard = card(root, "1. Allow the required permission");
        TextView permissionHelp = body("Android has blocked this app's Accessibility switch because it was installed outside an app store. You must approve it manually once.");
        permissionCard.addView(permissionHelp);
        permissionStatus = body("Checking permission…");
        permissionStatus.setTextColor(accent);
        permissionStatus.setPadding(0, dp(10), 0, dp(6));
        permissionCard.addView(permissionStatus);

        Button appInfo = button("Open Dual Touch app info");
        permissionCard.addView(appInfo);
        appInfo.setOnClickListener(v -> openAppInfo());

        Button accessibility = button("Open Accessibility settings");
        permissionCard.addView(accessibility);
        accessibility.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));

        TextView steps = body("On the app-info screen: tap ⋮ (top-right) → Allow restricted settings → confirm your phone lock. Then return to Accessibility and switch on “Dual Touch gesture service”.");
        steps.setPadding(0, dp(8), 0, 0);
        permissionCard.addView(steps);

        // Step 2: positions
        LinearLayout positionsCard = card(root, "2. Choose the two touch positions");
        positionsCard.addView(body("No pixel numbers needed. The app puts two draggable markers on top of your game. Move A and B onto the two buttons you want to press."));
        positionsStatus = body("Point A: not set     •     Point B: not set");
        positionsStatus.setTextColor(Color.rgb(120, 205, 255));
        positionsStatus.setPadding(0, dp(10), 0, dp(6));
        positionsCard.addView(positionsStatus);
        pickButton = button("Choose positions on screen");
        positionsCard.addView(pickButton);
        pickButton.setOnClickListener(v -> beginPicking());

        // Step 3: timing
        LinearLayout timingCard = card(root, "3. Set the tap speed");
        timingCard.addView(body("Both touch points press and release together. These settings apply to both points equally."));

        holdValue = body("");
        holdValue.setTextColor(text);
        holdValue.setTypeface(null, Typeface.BOLD);
        holdValue.setPadding(0, dp(12), 0, dp(2));
        timingCard.addView(holdValue);
        holdBar = new SeekBar(this);
        holdBar.setMax(4999); // 1..5000 ms, in 1 ms steps
        holdBar.setProgress(Math.max(0, Math.min(4999, holdMs - 1)));
        timingCard.addView(holdBar);
        holdBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                holdMs = 1 + progress;
                holdValue.setText("How long both touches stay down: " + holdMs + " ms (1–5000)");
                saveTiming();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });

        pauseValue = body("");
        pauseValue.setTextColor(text);
        pauseValue.setTypeface(null, Typeface.BOLD);
        pauseValue.setPadding(0, dp(12), 0, dp(2));
        timingCard.addView(pauseValue);
        pauseBar = new SeekBar(this);
        pauseBar.setMax(40); // 0..2000 ms, in 50 ms steps
        pauseBar.setProgress(Math.max(0, Math.min(40, pauseMs / 50)));
        timingCard.addView(pauseBar);
        pauseBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                pauseMs = progress * 50;
                pauseValue.setText("Pause before the next pair: " + pauseMs + " ms (0–2000)");
                saveTiming();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        holdValue.setText("How long both touches stay down: " + holdMs + " ms (1–5000)");
        pauseValue.setText("Pause before the next pair: " + pauseMs + " ms (0–2000)");
        TextView timingNote = body("0 ms asks Android to send the next pair immediately after the previous gesture finishes. Android still needs time to process each pair, so 0 ms is not zero total cycle time.");
        timingNote.setTextColor(muted);
        timingNote.setPadding(0, dp(6), 0, dp(2));
        timingCard.addView(timingNote);

        // Step 4: run
        LinearLayout runCard = card(root, "4. Start and stop");
        runCard.addView(body("After starting, switch to your game. A small STOP button will stay on screen so you can stop without reopening this app."));
        startButton = button("START BOTH TOUCHES");
        startButton.setBackground(tint(accent));
        startButton.setTextColor(Color.rgb(8, 28, 20));
        runCard.addView(startButton);
        startButton.setOnClickListener(v -> startClicking());

        Button stop = button("Stop");
        runCard.addView(stop);
        stop.setOnClickListener(v -> stopClicking("Stopped."));

        TextView footer = body("Note: this uses Android's Accessibility gesture system. Some games may ignore synthetic touches or restrict automation. It does not bypass anti-cheat. Test the two positions in a safe area first.");
        footer.setTextColor(Color.rgb(255, 195, 130));
        footer.setPadding(0, dp(16), 0, 0);
        root.addView(footer);

        setContentView(scroll);
        refreshStatus();
    }

    private LinearLayout card(LinearLayout parent, String heading) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(13), dp(14), dp(14));
        box.setBackground(round(panel, dp(15)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(13));
        parent.addView(box, lp);
        TextView h = new TextView(this);
        h.setText(heading);
        h.setTextColor(text);
        h.setTextSize(16);
        h.setTypeface(null, Typeface.BOLD);
        h.setPadding(0, 0, 0, dp(8));
        box.addView(h);
        return box;
    }

    private TextView body(String value) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextColor(muted);
        t.setTextSize(13);
        return t;
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTextColor(text);
        b.setBackground(round(Color.rgb(48, 62, 82), dp(11)));
        b.setMinHeight(dp(48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(5), 0, dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private GradientDrawable tint(int color) { return round(color, dp(11)); }

    private void openAppInfo() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()));
        startActivity(intent);
    }

    private boolean isServiceEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        ComponentName target = new ComponentName(this, DualTouchAccessibilityService.class);
        String full = target.flattenToString();
        String shortName = target.flattenToShortString();
        for (String item : enabled.split(":")) {
            if (full.equalsIgnoreCase(item) || shortName.equalsIgnoreCase(item)) return true;
        }
        return false;
    }

    private void beginPicking() {
        if (!isServiceEnabled()) {
            Toast.makeText(this, "First allow restricted settings and enable the Accessibility service in Step 1.", Toast.LENGTH_LONG).show();
            return;
        }
        prefs.edit().putBoolean("running", false).putBoolean("pick_mode", true).apply();
        Toast.makeText(this, "Switch to your game. Drag A and B onto the buttons, then tap Save positions.", Toast.LENGTH_LONG).show();
    }

    private void startClicking() {
        if (!isServiceEnabled()) {
            Toast.makeText(this, "Enable the Accessibility service in Step 1 first.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!prefs.getBoolean("positions_set", false)) {
            Toast.makeText(this, "Choose Point A and Point B first.", Toast.LENGTH_LONG).show();
            return;
        }
        prefs.edit().putBoolean("pick_mode", false).putBoolean("running", true).apply();
        Toast.makeText(this, "Both touch points are running. Switch to your game.", Toast.LENGTH_LONG).show();
        refreshStatus();
    }

    private void stopClicking(String message) {
        prefs.edit().putBoolean("running", false).apply();
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        refreshStatus();
    }

    private void saveTiming() {
        if (prefs != null) prefs.edit().putLong("hold", holdMs).putLong("interval", pauseMs).apply();
    }

    private void refreshStatus() {
        if (permissionStatus == null) return;
        boolean enabled = isServiceEnabled();
        permissionStatus.setText(enabled
                ? "✓ Accessibility service is enabled."
                : "Not enabled yet. Follow the app-info steps below.");
        if (positionsStatus != null) {
            boolean set = prefs.getBoolean("positions_set", false);
            if (set) {
                positionsStatus.setText("✓ Both positions saved. You can choose them again any time.");
            } else {
                positionsStatus.setText("Point A: not set     •     Point B: not set");
            }
        }
        if (pickButton != null) pickButton.setEnabled(enabled);
        if (startButton != null) startButton.setEnabled(enabled && prefs.getBoolean("positions_set", false));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
