package com.roblox.client;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;

public class OmegaOverlay {
    private static final String TAG = "OMEGA_OVERLAY";
    private static final String PKG = "com.roblox.client";

    private static boolean installed = false;
    private static String savedScript = "";
    private static boolean panelOpen = false;

    private static ViewGroup overlayRoot;
    private static View collapsedView;
    private static LinearLayout panelView;
    private static TextView statusView;
    private static EditText scriptField;
    private static Activity currentActivity;

    public static synchronized void install(Context context) {
        if (context == null) return;
        Application app = null;
        if (context instanceof Application) {
            app = (Application) context;
        } else if (context.getApplicationContext() instanceof Application) {
            app = (Application) context.getApplicationContext();
        }
        if (app == null) return;
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Lifecycle());
        Log.i(TAG, "OmegaOverlay installed");
    }

    public static void installFromStatic() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context) {
                install((Context) app);
                return;
            }
        } catch (Throwable t) {
            Log.w(TAG, "installFromStatic: " + t);
        }
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            int attempts = 0;
            @Override public void run() {
                if (++attempts > 100) return;
                try {
                    Class<?> at = Class.forName("android.app.ActivityThread");
                    Object app = at.getMethod("currentApplication").invoke(null);
                    if (app instanceof Context) {
                        install((Context) app);
                        return;
                    }
                } catch (Throwable ignored) {}
                new Handler(Looper.getMainLooper()).postDelayed(this, 50);
            }
        }, 50);
    }

    private static class Lifecycle implements Application.ActivityLifecycleCallbacks {
        @Override public void onActivityCreated(Activity a, Bundle b) {}
        @Override public void onActivityStarted(Activity a) {}
        @Override public void onActivityResumed(Activity a) {
            if (!PKG.equals(a.getPackageName())) return;
            if (currentActivity == a && overlayRoot != null && overlayRoot.getParent() != null) return;
            detachOverlay();
            currentActivity = a;
            attachOverlay(a);
        }
        @Override public void onActivityPaused(Activity a) {}
        @Override public void onActivityStopped(Activity a) {}
        @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
        @Override public void onActivityDestroyed(Activity a) {
            if (currentActivity == a) detachOverlay();
        }
    }

    private static void detachOverlay() {
        if (overlayRoot != null) {
            ViewParent p = overlayRoot.getParent();
            if (p instanceof ViewGroup) {
                ((ViewGroup) p).removeView(overlayRoot);
            }
        }
        overlayRoot = null;
        collapsedView = null;
        panelView = null;
        statusView = null;
        scriptField = null;
        currentActivity = null;
    }

    private static void attachOverlay(Activity activity) {
        FrameLayout root = new FrameLayout(activity);
        overlayRoot = root;
        buildUi(activity, root);

        View decor = activity.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) {
            Log.e(TAG, "DecorView is not ViewGroup");
            return;
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.leftMargin = dp(activity, 12);
        lp.topMargin = dp(activity, 120);
        ((ViewGroup) decor).addView(root, lp);
        Log.i(TAG, "Overlay attached to " + activity.getClass().getName());
    }

    private static void buildUi(final Activity activity, FrameLayout root) {
        // Collapsed button
        TextView collapsed = new TextView(activity);
        collapsed.setText("Ω");
        collapsed.setTextSize(20);
        collapsed.setTextColor(0xFFFFFFFF);
        collapsed.setGravity(Gravity.CENTER);
        collapsed.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8));
        collapsed.setBackground(rounded(0xFF1769E0, 0xFF69B4FF, dp(activity, 22), dp(activity, 1)));
        collapsed.setOnTouchListener(new DragTouchListener(true));
        collapsedView = collapsed;

        // Panel
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 10));
        panel.setBackground(rounded(0xE6101622, 0xFF3A7BD5, dp(activity, 14), dp(activity, 1)));

        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        int panelW = Math.min(dp(activity, 340), screenW - dp(activity, 24));
        if (panelW < dp(activity, 220)) panelW = screenW - dp(activity, 16);
        panel.setLayoutParams(new FrameLayout.LayoutParams(panelW, ViewGroup.LayoutParams.WRAP_CONTENT));
        panelView = panel;

        // Header
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(activity);
        title.setText("Omega Executor");
        title.setTextSize(13);
        title.setTextColor(0xFFB8D6FF);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        title.setOnTouchListener(new DragTouchListener(false));
        header.addView(title);

        TextView close = new TextView(activity);
        close.setText("×");
        close.setTextSize(22);
        close.setTextColor(0xFFFFFFFF);
        close.setPadding(dp(activity, 8), dp(activity, 2), dp(activity, 8), dp(activity, 2));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setPanelOpen(activity, false); }
        });
        header.addView(close);
        panel.addView(header);

        // EditText
        EditText field = new EditText(activity);
        field.setText(savedScript);
        field.setHint("Lua script...");
        field.setHintTextColor(0xFF7A8CA8);
        field.setTextColor(0xFFF2F7FF);
        field.setTextSize(12);
        field.setSingleLine(false);
        field.setMinLines(6);
        field.setMaxLines(10);
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setHorizontallyScrolling(false);
        field.setPadding(dp(activity, 8), dp(activity, 6), dp(activity, 8), dp(activity, 6));
        field.setBackground(rounded(0xFF0B111B, 0xFF2D405C, dp(activity, 8), dp(activity, 1)));
        LinearLayout.LayoutParams fieldLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fieldLp.setMargins(0, dp(activity, 4), 0, dp(activity, 4));
        field.setLayoutParams(fieldLp);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                savedScript = s == null ? "" : s.toString();
            }
        });
        panel.addView(field);
        scriptField = field;

        // Status
        TextView status = new TextView(activity);
        status.setText("Ready");
        status.setTextSize(11);
        status.setTextColor(0xFFA9E6B0);
        status.setMaxLines(6);
        status.setPadding(dp(activity, 4), dp(activity, 4), dp(activity, 4), dp(activity, 4));
        status.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(status);
        statusView = status;

        // Run button
        Button run = new Button(activity);
        run.setText("Run");
        run.setAllCaps(false);
        run.setTextSize(14);
        run.setTextColor(0xFFFFFFFF);
        run.setBackground(rounded(0xFF0F6B4F, 0xFF3FC58E, dp(activity, 8), dp(activity, 1)));
        LinearLayout.Layout
