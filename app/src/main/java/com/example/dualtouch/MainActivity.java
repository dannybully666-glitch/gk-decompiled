package com.example.dualtouch;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.graphics.Typeface;
import android.content.SharedPreferences;
import android.view.WindowManager;
import android.graphics.Color;

public class MainActivity extends Activity {
    private EditText ax, ay, bx, by, hold, interval;
    private TextView status;
    private SharedPreferences prefs;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(DualTouchAccessibilityService.PREFS, MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(22), dp(20), dp(24));
        root.setBackgroundColor(Color.rgb(15, 20, 31));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("DUAL TOUCH");
        title.setTextSize(25);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.WHITE);
        root.addView(title);

        TextView intro = new TextView(this);
        intro.setText("Dispatches two touch contacts in one Android gesture, with the same start time and hold duration.");
        intro.setTextColor(Color.LTGRAY);
        intro.setTextSize(14);
        intro.setPadding(0, dp(8), 0, dp(18));
        root.addView(intro);

        addLabel(root, "TOUCH POINT A  —  screen pixels");
        LinearLayout rowA = horizontal(root);
        ax = field(rowA, "X coordinate", "300");
        ay = field(rowA, "Y coordinate", "600");

        addLabel(root, "TOUCH POINT B  —  screen pixels");
        LinearLayout rowB = horizontal(root);
        bx = field(rowB, "X coordinate", "780");
        by = field(rowB, "Y coordinate", "600");

        addLabel(root, "TIMING");
        LinearLayout rowT = horizontal(root);
        hold = field(rowT, "Hold (ms)", "80");
        interval = field(rowT, "Interval (ms)", "250");

        TextView note = new TextView(this);
        note.setText("Coordinates are physical screen pixels, measured from the top-left. Hold is the time both contacts stay down. Interval is the minimum pause after a gesture completes before the next begins.");
        note.setTextColor(Color.LTGRAY);
        note.setTextSize(12);
        note.setPadding(0, dp(12), 0, dp(16));
        root.addView(note);

        Button accessibility = button("1. Enable accessibility service");
        root.addView(accessibility);
        accessibility.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));

        Button start = button("START SIMULTANEOUS TOUCH");
        root.addView(start);
        start.setOnClickListener(v -> {
            if (!isServiceEnabled()) {
                status.setText("Enable “Dual Touch gesture service” in Android Accessibility settings first.");
                return;
            }
            try {
                int x1 = number(ax), y1 = number(ay), x2 = number(bx), y2 = number(by);
                long h = Math.max(1, longNumber(hold));
                long gap = Math.max(0, longNumber(interval));
                if (x1 < 0 || y1 < 0 || x2 < 0 || y2 < 0) throw new NumberFormatException();
                prefs.edit().putInt("ax", x1).putInt("ay", y1)
                    .putInt("bx", x2).putInt("by", y2)
                    .putLong("hold", h).putLong("interval", gap)
                    .putBoolean("running", true).apply();
                status.setText("Running. Switch to Delta Force; use the notification/accessibility settings to stop by reopening this app.");
            } catch (Exception e) {
                status.setText("Please enter valid non-negative coordinates and timing values.");
            }
        });

        Button stop = button("STOP");
        root.addView(stop);
        stop.setOnClickListener(v -> {
            prefs.edit().putBoolean("running", false).apply();
            status.setText("Stopped.");
        });

        status = new TextView(this);
        status.setTextColor(Color.rgb(120, 220, 170));
        status.setTextSize(14);
        status.setPadding(0, dp(16), 0, dp(8));
        root.addView(status);

        TextView caution = new TextView(this);
        caution.setText("Compatibility note: Android Accessibility gestures are synthetic. Some games may ignore them or block automation. This app does not bypass anti-cheat or guarantee acceptance by Delta Force. Test in a safe training area.");
        caution.setTextColor(Color.rgb(255, 190, 120));
        caution.setTextSize(12);
        caution.setPadding(0, dp(14), 0, 0);
        root.addView(caution);

        setContentView(scroll);
    }

    private boolean isServiceEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        String target = new ComponentName(this, DualTouchAccessibilityService.class).flattenToString();
        for (String item : enabled.split(":")) if (target.equalsIgnoreCase(item)) return true;
        return false;
    }

    private void addLabel(LinearLayout root, String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(Color.rgb(110, 190, 255));
        label.setTextSize(12);
        label.setTypeface(null, Typeface.BOLD);
        label.setPadding(0, dp(12), 0, dp(7));
        root.addView(label);
    }

    private LinearLayout horizontal(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row);
        return row;
    }

    private EditText field(LinearLayout row, String hint, String value) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.GRAY);
        e.setTextSize(14);
        e.setPadding(dp(10), dp(8), dp(10), dp(8));
        e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(90, 110, 140)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1);
        lp.setMargins(0, 0, dp(8), dp(4));
        row.addView(e, lp);
        return e;
    }

    private Button button(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(54));
        lp.setMargins(0, dp(7), 0, dp(7));
        b.setLayoutParams(lp);
        return b;
    }

    private int number(EditText e) { return Integer.parseInt(e.getText().toString().trim()); }
    private long longNumber(EditText e) { return Long.parseLong(e.getText().toString().trim()); }
    private int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
}
