package com.roblox.client;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowManager;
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
    private static boolean retryStarted = false;
    private static String savedScript = "";
    private static boolean panelOpen = false;

    private static boolean wmMode = false;
    private static WindowManager wmEx;
    private static WindowManager.LayoutParams wmParams;
    private static ViewGroup overlayRoot;
    private static View collapsedView;
    private static LinearLayout panelView;
    private static TextView statusView;
    private static EditText scriptField;
    private static Activity currentActivity;

    public static synchronized void install(Context context) {
        if (installed) return;
        Application app = resolveApplication(context);
        if (app == null) {
            Log.i(TAG, "Application not ready in install(); scheduling retry");
            scheduleRetry();
            return;
        }
        installed = true;
        app.registerActivityLifecycleCallbacks(new Lifecycle());
        Log.i(TAG, "OmegaOverlay installed on " + app.getClass().getName());

        if (canDrawOverlays(app)) {
            tryAttachWindowOverlay(app);
        } else {
            Log.w(TAG, "SYSTEM_ALERT_WINDOW not granted yet; will attach on Activity");
        }
    }

    public static void installFromStatic() {
        install(null);
    }

    private static boolean canDrawOverlays(Context ctx) {
        try {
            return Settings.canDrawOverlays(ctx);
        } catch (Throwable t) {
            return false;
        }
    }

    private static Application resolveApplication(Context context) {
        if (context instanceof Application) return (Application) context;
        if (context != null) {
            try {
                Context appCtx = context.getApplicationContext();
                if (appCtx instanceof Application) return (Application) appCtx;
            } catch (Throwable ignored) {}
        }
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Application) return (Application) app;
        } catch (Throwable ignored) {}
        return null;
    }

    private static void scheduleRetry() {
        if (retryStarted || installed) return;
        retryStarted = true;
        final Handler handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(new Runnable() {
            int attempts = 0;
            @Override public void run() {
                if (installed) return;
                Application app = resolveApplication(null);
                if (app != null) {
                    install(app);
                    return;
                }
                if (++attempts < 300) handler.postDelayed(this, 100);
                else Log.e(TAG, "Gave up waiting for Application context");
            }
        }, 100);
    }

    private static void tryAttachWindowOverlay(final Context ctx) {
        if (overlayRoot != null || wmMode) return;
        try {
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) return;
            buildUi(ctx);

            int type = (Build.VERSION.SDK_INT >= 26)
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;

            int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    type,
                    flags,
                    PixelFormat.TRANSLUCENT
            );
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = dp(ctx, 12);
            lp.y = dp(ctx, 120);
            lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;

            wm.addView(overlayRoot, lp);
            wmEx = wm;
            wmParams = lp;
            wmMode = true;
            Log.i(TAG, "Window overlay attached type=" + type);
        } catch (Throwable t) {
            Log.e(TAG, "Window overlay attach failed", t);
            overlayRoot = null;
        }
    }

    private static void attachDecorOverlay(Activity activity) {
        if (overlayRoot != null) return;
        try {
            buildUi(activity);
            View decor = activity.getWindow().getDecorView();
            if (!(decor instanceof ViewGroup)) return;
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.leftMargin = dp(activity, 12);
            lp.topMargin = dp(activity, 120);
            ((ViewGroup) decor).addView(overlayRoot, lp);
            overlayRoot.bringToFront();
            wmMode = false;
            Log.i(TAG, "Decor overlay attached to " + activity.getClass().getName());
        } catch (Throwable t) {
            Log.e(TAG, "Decor overlay attach failed", t);
        }
    }

    private static void detachOverlay() {
        if (overlayRoot != null) {
            try {
                if (wmMode && wmEx != null) {
                    wmEx.removeView(overlayRoot);
                } else {
                    ViewParent p = overlayRoot.getParent();
                    if (p instanceof ViewGroup) ((ViewGroup) p).removeView(overlayRoot);
                }
            } catch (Throwable ignored) {}
        }
        overlayRoot = null;
        collapsedView = null;
        panelView = null;
        statusView = null;
        scriptField = null;
        wmMode = false;
        wmEx = null;
        wmParams = null;
    }

    private static class Lifecycle implements Application.ActivityLifecycleCallbacks {
        @Override public void onActivityCreated(Activity a, Bundle b) {}
        @Override public void onActivityStarted(Activity a) {}
        @Override public void onActivityResumed(Activity a) {
            if (!PKG.equals(a.getPackageName())) return;
            currentActivity = a;
            Log.i(TAG, "onActivityResumed: " + a.getClass().getName());
            if (overlayRoot == null) {
                if (canDrawOverlays(a)) tryAttachWindowOverlay(a);
                else attachDecorOverlay(a);
            } else if (!wmMode && canDrawOverlays(a)) {
                detachOverlay();
                tryAttachWindowOverlay(a);
            }
        }
        @Override public void onActivityPaused(Activity a) {}
        @Override public void onActivityStopped(Activity a) {}
        @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
        @Override public void onActivityDestroyed(Activity a) {
            if (currentActivity == a) currentActivity = null;
        }
    }

    private static void buildUi(Context ctx) {
        FrameLayout root = new FrameLayout(ctx);
        root.setClickable(true);
        overlayRoot = root;

        TextView collapsed = new TextView(ctx);
        collapsed.setText("Ω");
        collapsed.setTextSize(20);
        collapsed.setTextColor(0xFFFFFFFF);
        collapsed.setGravity(Gravity.CENTER);
        collapsed.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));
        collapsed.setBackground(rounded(0xFF1769E0, 0xFF69B4FF, dp(ctx, 22), dp(ctx, 1)));
        collapsed.setOnTouchListener(new DragTouchListener(true));
        FrameLayout.LayoutParams collapsedLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        collapsedLp.gravity = Gravity.TOP | Gravity.START;
        collapsed.setLayoutParams(collapsedLp);
        collapsedView = collapsed;

        LinearLayout panel = new LinearLayout(ctx);
        panel.setClickable(true);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 10));
        panel.setBackground(rounded(0xE6101622, 0xFF3A7BD5, dp(ctx, 14), dp(ctx, 1)));

        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int panelW = Math.min(dp(ctx, 340), dm.widthPixels - dp(ctx, 24));
        if (panelW < dp(ctx, 220)) panelW = dm.widthPixels - dp(ctx, 16);
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(panelW, ViewGroup.LayoutParams.WRAP_CONTENT);
        panelLp.gravity = Gravity.TOP | Gravity.START;
        panel.setLayoutParams(panelLp);
        panelView = panel;

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(ctx);
        title.setText("Omega Executor");
        title.setTextSize(13);
        title.setTextColor(0xFFB8D6FF);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        title.setOnTouchListener(new DragTouchListener(false));
        header.addView(title);

        TextView close = new TextView(ctx);
        close.setText("×");
        close.setTextSize(22);
        close.setTextColor(0xFFFFFFFF);
        close.setGravity(Gravity.CENTER);
        close.setClickable(true);
        close.setFocusable(true);
        close.setMinWidth(dp(ctx, 40));
        close.setMinHeight(dp(ctx, 40));
        close.setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6));
        close.setBackground(rounded(0xFF24324A, 0xFF4B6288, dp(ctx, 8), dp(ctx, 1)));
        close.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Log.i(TAG, "Close clicked");
                setPanelOpen(false);
            }
        });
        header.addView(close);
        panel.addView(header);

        EditText field = new EditText(ctx);
        field.setText(savedScript);
        field.setHint("Lua script...");
        field.setHintTextColor(0xFF7A8CA8);
        field.setTextColor(0xFFF2F7FF);
        field.setTextSize(12);
        field.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setSingleLine(false);
        field.setMinLines(6);
        field.setMaxLines(10);
        field.setFocusable(true);
        field.setFocusableInTouchMode(true);
        field.setClickable(true);
        field.setCursorVisible(true);
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setHorizontallyScrolling(false);
        field.setPadding(dp(ctx, 8), dp(ctx, 6), dp(ctx, 8), dp(ctx, 6));
        field.setBackground(rounded(0xFF0B111B, 0xFF2D405C, dp(ctx, 8), dp(ctx, 1)));
        LinearLayout.LayoutParams fieldLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fieldLp.setMargins(0, dp(ctx, 4), 0, dp(ctx, 4));
        field.setLayoutParams(fieldLp);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                savedScript = s == null ? "" : s.toString();
            }
        });
        field.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    showImeNow(v.getContext(), (EditText) v);
                }
                return false;
            }
        });
        panel.addView(field);
        scriptField = field;

        TextView status = new TextView(ctx);
        status.setText("Ready");
        status.setTextSize(11);
        status.setTextColor(0xFFA9E6B0);
        status.setMaxLines(6);
        status.setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4));
        status.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(status);
        statusView = status;

        Button run = new Button(ctx);
        run.setText("Run");
        run.setAllCaps(false);
        run.setTextSize(14);
        run.setTextColor(0xFFFFFFFF);
        run.setClickable(true);
        run.setBackground(rounded(0xFF0F6B4F, 0xFF3FC58E, dp(ctx, 8), dp(ctx, 1)));
        LinearLayout.LayoutParams runLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 44));
        runLp.setMargins(0, dp(ctx, 6), 0, 0);
        run.setLayoutParams(runLp);
        run.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runPressed(); }
        });
        panel.addView(run);

        root.addView(collapsed);
        root.addView(panel);

        panelOpen = false;
        panel.setVisibility(View.GONE);
        collapsed.setVisibility(View.VISIBLE);
    }

    private static void setPanelOpen(boolean open) {
        if (panelView == null || collapsedView == null) return;
        panelOpen = open;
        Context ctx = overlayRoot != null ? overlayRoot.getContext() : null;

        if (open) {
            collapsedView.setVisibility(View.GONE);
            panelView.setVisibility(View.VISIBLE);
        } else {
            if (ctx != null) hideIme(ctx, scriptField);
            panelView.setVisibility(View.GONE);
            collapsedView.setVisibility(View.VISIBLE);
        }

        applyWindowFlags();

        if (open && ctx != null) {
            final Context fctx = ctx;
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override public void run() {
                    showImeNow(fctx, scriptField);
                }
            }, 150);
            if (wmMode && overlayRoot != null) {
                overlayRoot.post(new Runnable() {
                    @Override public void run() {
                        if (!wmMode || wmEx == null || wmParams == null || overlayRoot == null) return;
                        DisplayMetrics dm = overlayRoot.getContext().getResources().getDisplayMetrics();
                        int w = overlayRoot.getWidth();
                        int h = overlayRoot.getHeight();
                        int maxX = Math.max(0, dm.widthPixels - (w > 0 ? w : dp(overlayRoot.getContext(), 320)));
                        int maxY = Math.max(0, dm.heightPixels - (h > 0 ? h : dp(overlayRoot.getContext(), 320)));
                        wmParams.x = Math.max(0, Math.min(maxX, wmParams.x));
                        wmParams.y = Math.max(0, Math.min(maxY, wmParams.y));
                        try { wmEx.updateViewLayout(overlayRoot, wmParams); } catch (Throwable ignored) {}
                    }
                });
            }
        }
    }

    private static void applyWindowFlags() {
        if (!wmMode || wmEx == null || wmParams == null || overlayRoot == null) return;
        if (panelOpen) {
            wmParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            wmParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        } else {
            wmParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            wmParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        }
        try {
            wmEx.updateViewLayout(overlayRoot, wmParams);
        } catch (Throwable t) {
            Log.w(TAG, "updateViewLayout failed: " + t);
        }
    }

    private static void showImeNow(Context ctx, EditText field) {
        if (ctx == null || field == null) return;
        try {
            field.requestFocus();
            field.setSelection(field.getText().length());
            InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        } catch (Throwable t) {
            Log.w(TAG, "showIme failed: " + t);
        }
    }

    private static void hideIme(Context ctx, EditText field) {
        if (ctx == null || field == null) return;
        try {
            InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
        } catch (Throwable ignored) {}
    }

    private static void runPressed() {
        if (scriptField == null) return;
        String script = scriptField.getText().toString();
        if (script.trim().length() == 0) {
            setStatus("Empty script", true);
            return;
        }
        savedScript = script;
        Log.i(TAG, "RUN len=" + script.length());
        int logLen = Math.min(script.length(), 3000);
        Log.i(TAG, "SCRIPT_BEGIN\n" + script.substring(0, logLen) + "\nSCRIPT_END");
        setStatus("Running (" + script.length() + " chars)...", false);
        try {
            Class<?> nativeCls = Class.forName("com.roblox.client.OmegaNative");
            Method run = nativeCls.getMethod("run", String.class);
            Object res = run.invoke(null, script);
            setStatus(res == null ? "OK" : "OK: " + res, false);
            Log.i(TAG, "Native run returned: " + res);
        } catch (ClassNotFoundException e) {
            setStatus("Demo: script accepted (" + script.length() + " chars). Lua VM hook not installed yet.", false);
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            setStatus("ERROR: " + cause.getClass().getSimpleName() + ": " + cause.getMessage(), true);
            Log.e(TAG, "Run failed", cause);
        }
    }

    private static void setStatus(final String msg, final boolean error) {
        Log.i(TAG, "STATUS: " + msg);
        if (statusView == null) return;
        statusView.post(new Runnable() {
            @Override public void run() {
                if (statusView == null) return;
                statusView.setText(msg);
                statusView.setTextColor(error ? 0xFFFF8A8A : 0xFFA9E6B0);
            }
        });
    }

    private static class DragTouchListener implements View.OnTouchListener {
        private final boolean toggleOnTap;
        private float downRawX, downRawY;
        private int startX, startY;
        private boolean moved;

        DragTouchListener(boolean toggleOnTap) { this.toggleOnTap = toggleOnTap; }

        @Override public boolean onTouch(View v, MotionEvent e) {
            if (overlayRoot == null) return false;
            Context ctx = v.getContext();
            int action = e.getActionMasked();
            int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();

            if (action == MotionEvent.ACTION_DOWN) {
                downRawX = e.getRawX();
                downRawY = e.getRawY();
                if (wmMode && wmParams != null) {
                    startX = wmParams.x;
                    startY = wmParams.y;
                } else {
                    ViewGroup.LayoutParams raw = overlayRoot.getLayoutParams();
                    if (raw instanceof FrameLayout.LayoutParams) {
                        startX = ((FrameLayout.LayoutParams) raw).leftMargin;
                        startY = ((FrameLayout.LayoutParams) raw).topMargin;
                    }
                }
                moved = false;
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = e.getRawX() - downRawX;
                float dy = e.getRawY() - downRawY;
                if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                if (moved) {
                    int w = overlayRoot.getWidth();
                    int h = overlayRoot.getHeight();
                    DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                    int maxX = Math.max(0, dm.widthPixels - (w > 0 ? w : dp(ctx, 64)));
                    int maxY = Math.max(0, dm.heightPixels - (h > 0 ? h : dp(ctx, 64)));
                    int nx = Math.max(0, Math.min(maxX, startX + Math.round(dx)));
                    int ny = Math.max(0, Math.min(maxY, startY + Math.round(dy)));
                    if (wmMode && wmEx != null && wmParams != null) {
                        wmParams.x = nx;
                        wmParams.y = ny;
                        try { wmEx.updateViewLayout(overlayRoot, wmParams); } catch (Throwable ignored) {}
                    } else {
                        ViewGroup.LayoutParams raw = overlayRoot.getLayoutParams();
                        if (raw instanceof FrameLayout.LayoutParams) {
                            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) raw;
                            lp.leftMargin = nx;
                            lp.topMargin = ny;
                            overlayRoot.setLayoutParams(lp);
                        }
                    }
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP) {
                if (!moved && toggleOnTap) {
                    setPanelOpen(!panelOpen);
                }
                return true;
            } else if (action == MotionEvent.ACTION_CANCEL) {
                moved = false;
                return false;
            }
            return false;
        }
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable rounded(int fill, int stroke, float radius, int strokeWidth) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (strokeWidth > 0) d.setStroke(strokeWidth, stroke);
        return d;
    }
}
