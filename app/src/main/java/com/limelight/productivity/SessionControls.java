package com.limelight.productivity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.http.HostHttpResponseException;
import com.limelight.preferences.PreferenceConfiguration;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public final class SessionControls {
    public interface Host {
        void toggleKeyboardAfterMenu();
        void pasteFromSessionMenu();
        void setTrackpadMode(boolean trackpad);
        boolean isTrackpadMode();
        void qualitySelectionChanged();
        void toggleDetails();
        void disconnectFromSessionMenu();
        void switchMonitor(String displayName);
    }

    private final Activity activity;
    private final Host host;
    private final NvConnection connection;
    private final FrameLayout parent;
    private final TextView handle;
    private final View edgeReveal;
    private final WorkKeyBar keyBar;
    private final AtomicInteger displayGeneration = new AtomicInteger();
    private volatile List<DisplayInfo> displays = Collections.emptyList();
    private volatile boolean monitorSupported;
    private float downY;
    private float startY;
    private boolean dragging;

    public SessionControls(Activity activity, Host host, NvConnection connection,
                           FrameLayout parent) {
        this.activity = activity;
        this.host = host;
        this.connection = connection;
        this.parent = parent;
        this.keyBar = new WorkKeyBar(activity, connection);

        handle = new TextView(activity);
        handle.setText("•••");
        handle.setTextColor(Color.WHITE);
        handle.setTextSize(16);
        handle.setGravity(Gravity.CENTER);
        handle.setBackgroundColor(0x99000000);
        handle.setContentDescription("Session menu");
        int width = dp(32);
        int height = dp(72);
        FrameLayout.LayoutParams handleParams = new FrameLayout.LayoutParams(width, height, Gravity.END | Gravity.CENTER_VERTICAL);
        handleParams.setMargins(0, 0, 0, 0);
        parent.addView(handle, handleParams);
        final SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        if (prefs.getBoolean("handle_hidden", false)) {
            handle.setVisibility(View.GONE);
        }
        else {
            handle.post(new Runnable() {
                @Override
                public void run() {
                    handle.setY(prefs.getFloat("handle_y", handle.getY()));
                }
            });
        }
        handle.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downY = startY = event.getRawY();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(event.getRawY() - downY) > dp(6)) {
                            dragging = true;
                        }
                        if (dragging) {
                            float y = startY + event.getRawY() - downY;
                            y = Math.max(0, Math.min(parent.getHeight() - handle.getHeight(), y));
                            handle.setY(y);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (dragging) {
                            prefs.edit().putFloat("handle_y", handle.getY()).apply();
                        }
                        else {
                            showSessionSheet();
                        }
                        return true;
                    default:
                        return true;
                }
            }
        });

        edgeReveal = new View(activity);
        edgeReveal.setContentDescription("Show session menu");
        edgeReveal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showHandle();
            }
        });
        parent.addView(edgeReveal, new FrameLayout.LayoutParams(dp(10), ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END));
        edgeReveal.setVisibility(prefs.getBoolean("handle_hidden", false) ? View.VISIBLE : View.GONE);
        keyBar.attach(parent);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    public void onConnected() {
        final int generation = displayGeneration.incrementAndGet();
        monitorSupported = connection.getPinnedDisplay() != null;
        displays = Collections.emptyList();
        if (!monitorSupported) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                for (int attempt = 0; attempt < 21; attempt++) {
                    try {
                        final List<DisplayInfo> result = ProductivityXml.parseDisplayList(connection.getDisplayList());
                        if (generation == displayGeneration.get()) {
                            displays = result;
                            monitorSupported = connection.getPinnedDisplay() != null;
                        }
                        return;
                    } catch (HostHttpResponseException e) {
                        if (generation != displayGeneration.get()) {
                            return;
                        }
                        if (ProductivityXml.hidesDisplayPicker(e.getErrorCode())) {
                            monitorSupported = false;
                            return;
                        }
                        if (!ProductivityXml.isRetryableDisplayListStatus(e.getErrorCode())) {
                            monitorSupported = false;
                            return;
                        }
                    } catch (IOException | RuntimeException e) {
                        monitorSupported = false;
                        return;
                    }
                    if (attempt < 20) {
                        SystemClock.sleep(500);
                    }
                }
                monitorSupported = false;
            }
        }, "Monitor discovery").start();
    }

    private void showSessionSheet() {
        final ArrayList<String> items = new ArrayList<>();
        if (monitorSupported) {
            items.add(activity.getString(R.string.menu_monitor));
        }
        items.add(activity.getString(R.string.menu_keyboard));
        items.add(activity.getString(R.string.menu_paste));
        final String mouse = activity.getString(host.isTrackpadMode() ?
                R.string.menu_use_direct_touch : R.string.menu_use_trackpad);
        items.add(mouse);
        items.add(activity.getString(R.string.menu_quality));
        items.add(activity.getString(R.string.menu_details));
        items.add(activity.getString(R.string.menu_disconnect));
        items.add("Hide handle");
        new AlertDialog.Builder(activity)
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String action = items.get(which);
                        if (action.equals(activity.getString(R.string.menu_monitor))) {
                            showMonitorPicker();
                        }
                        else if (action.equals(activity.getString(R.string.menu_keyboard))) {
                            host.toggleKeyboardAfterMenu();
                        }
                        else if (action.equals(activity.getString(R.string.menu_paste))) {
                            host.pasteFromSessionMenu();
                        }
                        else if (action.equals(mouse)) {
                            host.setTrackpadMode(!host.isTrackpadMode());
                        }
                        else if (action.equals(activity.getString(R.string.menu_quality))) {
                            showQualityPicker();
                        }
                        else if (action.equals(activity.getString(R.string.menu_details))) {
                            host.toggleDetails();
                        }
                        else if (action.equals(activity.getString(R.string.menu_disconnect))) {
                            host.disconnectFromSessionMenu();
                        }
                        else {
                            hideHandle();
                        }
                    }
                }).show();
    }

    private void showMonitorPicker() {
        final List<DisplayInfo> snapshot = displays;
        if (snapshot.isEmpty()) {
            Toast.makeText(activity, "Monitor list is still loading", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[snapshot.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = snapshot.get(i).toString();
        }
        new AlertDialog.Builder(activity).setTitle(R.string.menu_monitor)
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        host.switchMonitor(snapshot.get(which).name);
                    }
                }).show();
    }

    private void showQualityPicker() {
        final String[] values = activity.getResources().getStringArray(R.array.quality_preset_values);
        final String selected = PreferenceManager.getDefaultSharedPreferences(activity)
                .getString(PreferenceConfiguration.QUALITY_PREF_STRING, QualityPolicy.AUTOMATIC);
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(selected)) {
                checked = i;
            }
        }
        new AlertDialog.Builder(activity).setTitle(R.string.menu_quality)
                .setSingleChoiceItems(R.array.quality_preset_names, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                                .putString(PreferenceConfiguration.QUALITY_PREF_STRING, values[which]).apply();
                        dialog.dismiss();
                        host.qualitySelectionChanged();
                    }
                }).show();
    }

    private void hideHandle() {
        handle.setVisibility(View.GONE);
        edgeReveal.setVisibility(View.VISIBLE);
        activity.getPreferences(Context.MODE_PRIVATE).edit().putBoolean("handle_hidden", true).apply();
    }

    private void showHandle() {
        handle.setVisibility(View.VISIBLE);
        edgeReveal.setVisibility(View.GONE);
        activity.getPreferences(Context.MODE_PRIVATE).edit().putBoolean("handle_hidden", false).apply();
    }

    public void setKeyboardVisible(boolean visible, int insetHeight) {
        keyBar.setVisible(visible, insetHeight);
    }

    public void releaseModifiers() {
        keyBar.releaseModifiers();
    }

    public void onKeyTyped() {
        keyBar.onKeyTyped();
    }

    public void close() {
        displayGeneration.incrementAndGet();
        keyBar.releaseModifiers();
        parent.removeView(handle);
        parent.removeView(edgeReveal);
        keyBar.detach();
    }
}
