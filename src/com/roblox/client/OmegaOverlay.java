package com.roblox.client;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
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
    private static boolean retryStarted = false;
    private static String savedScript = "";
    private static boolean panelOpen = false;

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
            Log.i(TAG, "Application context not ready in install(); scheduling retry");
            scheduleRetry();
            return;
        }
        installed = true;
        app.registerActivityLifecycleCallbacks(new Lifecycle());
        Log.i(TAG, "OmegaOverlay installed on " + app.getClass().getName());
    }

    public static void installFromStatic() {
        install(null);
    }

    private static Application resolveApplication(Context context) {
        if (context instanceof Application) {
            return (Application) context;
        }
        if (context != null) {
            try {
                Context appCtx = context.getApplicationContext();
                if (appCtx instanceof Application) {
                    return (Application) appCtx;
                }
            } catch (Throwable ignored) {}
        }
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Application) {
                return (Application) app;
            }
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
                    synchronized (OmegaOverlay.class) {
                        if (!installed) {
                            installed = true;
                            app.registerActivityLifecycleCallbacks(new Lifecycle());
                            Log.i(TAG, "OmegaOverlay installed after retry on " + app.getClass().getName());
                        }
                    }
                    return;
                }
                if (++attempts < 300) {
                    handler.postDelayed(this, 100);
                } else {
                    Log.e(TAG, "Gave up waiting for Application context");
                }
            }
        }, 100);
    }

    private static class Lifecycle implements Application.ActivityLifecycleCallbacks {
        @Override public void onActivityCreated(Activity a, Bundle b) {}
        @Override public void onActivityStarted(Activity a) {}
        @Override public void onActivityResumed(Activity a) {
            if (!PKG.equals(a.getPackageName())) return;
            Log.i(TAG, "onActivityResumed: " + a.getClass().getName());
            if (currentActivity == a && overlayRoot != null && overlayRoot.getParent() != null) {
                overlayRoot.bringToFront();
                return;
            }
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
        final FrameLayout root = new FrameLayout(activity);
        root.setClickable(true);
        overlayRoot = root;
        buildUi(activity, root);

        View decor = activity.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) {
            Log.e(TAG, "DecorView is not ViewGroup: " + decor);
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
        root.bringToFront();
        Log.i(TAG, "Overlay attached to " + activity.getClass().getName());

        // Roblox может добавлять свои View позже; возвращаем оверлей наверх
        root.postDelayed(new Runnable() {
            @Override public void run() {
                if (overlayRoot != null) overlayRoot.bringToFront();
            }
        }, 1000);
        root.postDelayed(new Runnable() {
            @Override public void run() {
                if (overlayRoot != null) overlayRoot.bringToFront();
            }
        }, 3000);
    }

    private static void buildUi(final Activity activity, FrameLayout root) {
        // Свёрнутая кнопка Ω
        TextView collapsed = new TextView(activity);
        collapsed.setText("Ω");
        collapsed.setTextSize(20);
        collapsed.setTextColor(0xFFFFFFFF);
        collapsed.setGravity(Gravity.CENTER);
        collapsed.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8));
        collapsed.setBackground(rounded(0xFF1769E0, 0xFF69B4FF, dp(activity, 22), dp(activity, 1)));
        collapsed.setOnTouchListener(new DragTouchListener(true));
        FrameLayout.LayoutParams collapsedLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        collapsedLp.gravity = Gravity.TOP | Gravity.START;
        collapsed.setLayoutParams(collapsedLp);
        collapsedView = collapsed;

        // Панель
        LinearLayout panel = new LinearLayout(activity);
        panel.setClickable(true);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 10));
        panel.setBackground(rounded(0xE6101622, 0xFF3A7BD5, dp(activity, 14), dp(activity, 1)));

        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        int panelW = Math.min(dp(activity, 340), screenW - dp(activity, 24));
        if (panelW < dp(activity, 220)) panelW = screenW - dp(activity, 16);
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
                panelW, ViewGroup.LayoutParams.WRAP_CONTENT);
        panelLp.gravity = Gravity.TOP | Gravity.START;
        panel.setLayoutParams(panelLp);
        panelView = panel;

        // Заголовок
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(activity);
        title.setText("Omega Executor");
        title.setTextSize(13);
        title.setTextColor(0xFFB8D6FF);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        title.setOnTouchListener(new DragTouchListener(false));
        header.addView(title);

        TextView close = new TextView(activity);
        close.setText("×");
        close.setTextSize(24);
        close.setTextColor(0xFFFFFFFF);
        close.setGravity(Gravity.CENTER);
        close.setClickable(true);
        close.setFocusable(true);
        close.setPadding(dp(activity, 12), dp(activity, 4), dp(activity, 12), dp(activity, 4));
        close.setBackground(rounded(0xFF24324A, 0xFF4B6288, dp(activity, 6), dp(activity, 1)));
        close.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Log.i(TAG, "Close button clicked");
                setPanelOpen(activity, false);
            }
        });
        header.addView(close);
        panel.addView(header);

        // Поле ввода
        EditText field = new EditText(activity);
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
        field.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    showIme(activity, field);
                }
                return false;
            }
        });
        panel.addView(field);
        scriptField = field;

        // Статус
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

        // Кнопка Run
        Button run = new Button(activity);
        run.setText("Run");
        run.setAllCaps(false);
        run.setTextSize(14);
        run.setTextColor(0xFFFFFFFF);
        run.setClickable(true);
        run.setBackground(rounded(0xFF0F6B4F, 0xFF3FC58E, dp(activity, 8), dp(activity, 1)));
        LinearLayout.LayoutParams runLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 44));
        runLp.setMargins(0, dp(activity, 6), 0, 0);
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

    private static void showIme(final Context ctx, final EditText field) {
        if (field == null) return;
        field.post(new Runnable() {
            @Override public void run() {
                try {
                    field.requestFocus();
                    field.setSelection(field.getText().length());
                    InputMethodManager imm = (InputMethodManager)
                            ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "showIme failed: " + t);
                }
            }
        });
    }

    private static void setPanelOpen(Context ctx, boolean open) {
        if (panelView == null || collapsedView == null) return;
        panelOpen = open;
        if (open) {
            collapsedView.setVisibility(View.GONE);
            panelView.setVisibility(View.VISIBLE);
            if (overlayRoot != null) overlayRoot.bringToFront();
            showIme(ctx, scriptField);
        } else {
            try {
                InputMethodManager imm = (InputMethodManager)
                        ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null && scriptField != null) {
                    imm.hideSoftInputFromWindow(scriptField.getWindowToken(), 0);
                }
            } catch (Throwable ignored) {}
            panelView.setVisibility(View.GONE);
            collapsedView.setVisibility(View.VISIBLE);
            if (overlayRoot != null) overlayRoot.bringToFront();
        }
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
        private int startLeft, startTop;
        private boolean moved;

        DragTouchListener(boolean toggleOnTap) { this.toggleOnTap = toggleOnTap; }

        @Override public boolean onTouch(View v, MotionEvent e) {
            if (overlayRoot == null) return false;
            ViewGroup.LayoutParams raw = overlayRoot.getLayoutParams();
            if (!(raw instanceof FrameLayout.LayoutParams)) return false;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) raw;
            int action = e.getActionMasked();
            Context ctx = v.getContext();
            int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();

            if (action == MotionEvent.ACTION_DOWN) {
                downRawX = e.getRawX();
                downRawY = e.getRawY();
                startLeft = lp.leftMargin;
                startTop = lp.topMargin;
                moved = false;
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = e.getRawX() - downRawX;
                float dy = e.getRawY() - downRawY;
                if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                if (moved) {
                    int w = overlayRoot.getWidth();
                    int h = overlayRoot.getHeight();
                    android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                    int maxLeft = Math.max(0, dm.widthPixels - (w > 0 ? w : dp(ctx, 60)));
                    int maxTop = Math.max(0, dm.heightPixels - (h > 0 ? h : dp(ctx, 60)));
                    lp.leftMargin = Math.max(0, Math.min(maxLeft, startLeft + Math.round(dx)));
                    lp.topMargin = Math.max(0, Math.min(maxTop, startTop + Math.round(dy)));
                    overlayRoot.setLayoutParams(lp);
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP) {
                if (!moved && toggleOnTap) {
                    setPanelOpen(ctx, !panelOpen);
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
