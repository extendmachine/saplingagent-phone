package org.saplingagent.android;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * A translucent window over other apps that says what the AI is doing, with a Stop button.
 * It belongs to the phone-control accessibility service, so it needs no further permission.
 * Touches pass through everything but Stop. Views are used on the main thread only.
 */
final class PhoneOverlay {
    static final String PREFERENCE = "floating-window";
    private static final String TAG = "SaplingagentPhone";
    private static final long THINKING_DELAY_MS = 900;
    private static final PhoneOverlayState STATE = new PhoneOverlayState();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable RENDER = PhoneOverlay::render;

    private static PhoneControlService owner;
    private static LinearLayout panel;
    private static TextView title;
    private static TextView headline;
    private static TextView detail;
    private static TextView stop;
    private static WindowManager.LayoutParams panelLayout;
    private static WindowManager.LayoutParams stopLayout;
    private static boolean atBottom;
    private static int concealed;

    private PhoneOverlay() { }

    static boolean enabled(Context context) {
        return context.getSharedPreferences("android-app", Context.MODE_PRIVATE).getBoolean(PREFERENCE, true);
    }

    static void setEnabled(Context context, boolean on) {
        SharedPreferences.Editor editor = context.getSharedPreferences("android-app", Context.MODE_PRIVATE).edit();
        editor.putBoolean(PREFERENCE, on).apply();
        STATE.setEnabled(on);
        refresh(0);
    }

    static void appOnScreen(boolean onScreen) {
        STATE.setAppOnScreen(onScreen);
        refresh(0);
    }

    static boolean blocked() { return STATE.blocked(); }
    static boolean watching() { return STATE.watching(); }

    /** Returns false when the user pressed Stop; the action must not run. */
    static boolean begin(Context context, String app, String step, String purpose) {
        STATE.setEnabled(enabled(context));
        STATE.setAppOnScreen(StandaloneService.backgroundSince == 0);
        boolean allowed = STATE.begin(app, step, purpose, SystemClock.elapsedRealtime());
        refresh(0);
        return allowed;
    }

    static void finish() {
        STATE.finish(SystemClock.elapsedRealtime());
        // Actions often follow each other at once; do not flash "thinking" in between.
        refresh(THINKING_DELAY_MS);
    }

    static void runs(Integer runs) {
        boolean before = STATE.watching();
        STATE.runs(runs, SystemClock.elapsedRealtime());
        if (before && !STATE.watching()) refresh(0);
    }

    static void reset() {
        STATE.reset();
        refresh(0);
    }

    /** The accessibility service ended or its screen changed shape; its windows are built again when needed. */
    static void rebuild() {
        MAIN.post(() -> { remove(); render(); });
    }

    private static void refresh(long delay) {
        MAIN.removeCallbacks(RENDER);
        MAIN.postDelayed(RENDER, delay);
    }

    /** Runs the action with the window hidden, so a screenshot shows only the app below. */
    static String concealed(Capture action) throws InterruptedException {
        boolean hide = STATE.visible();
        try {
            if (hide) onMain(() -> { concealed++; applyVisibility(); return true; });
            return action.take();
        } finally {
            if (hide) MAIN.post(() -> { concealed--; applyVisibility(); });
        }
    }

    /** Moves the window to the other end of the screen if a touch at this point would land under it. */
    static void clear(float x, float y) throws InterruptedException {
        if (!STATE.visible()) return;
        onMain(() -> {
            if (panel == null || !panel.isAttachedToWindow()) return false;
            int[] corner = new int[2];
            panel.getLocationOnScreen(corner);
            int margin = dp(8);
            Rect bounds = new Rect(corner[0] - margin, corner[1] - margin,
                corner[0] + panel.getWidth() + margin, corner[1] + panel.getHeight() + margin);
            if (!bounds.contains(Math.round(x), Math.round(y))) return false;
            atBottom = !atBottom;
            place();
            return true;
        });
    }

    interface Capture { String take() throws InterruptedException; }
    private interface Change { boolean apply(); }

    /** Applies a change and, if it changed anything, waits until the display has drawn it. */
    private static void onMain(Change change) throws InterruptedException {
        CountDownLatch drawn = new CountDownLatch(1);
        MAIN.post(() -> {
            boolean changed = false;
            try { changed = change.apply(); }
            catch (RuntimeException failure) { Log.w(TAG, "Floating window: " + failure.getMessage()); }
            if (!changed) { drawn.countDown(); return; }
            Choreographer.getInstance().postFrameCallback(first ->
                Choreographer.getInstance().postFrameCallback(second -> MAIN.postDelayed(drawn::countDown, 50)));
        });
        // Frame callbacks stop while the display is off.
        drawn.await(500, TimeUnit.MILLISECONDS);
    }

    private static void render() {
        PhoneControlService service = PhoneControlService.active();
        if (owner != service) remove();
        if (service == null || !STATE.visible()) { remove(); return; }
        try {
            if (panel == null) build(service);
            String app = STATE.app();
            title.setText(app == null ? service.getString(R.string.overlay_phone) : service.getString(R.string.overlay_app, app));
            String now = STATE.headline();
            headline.setText(now == null ? service.getString(R.string.overlay_thinking) : now);
            String below = STATE.detail();
            detail.setText(below == null ? "" : below);
        } catch (RuntimeException failure) {
            // Phone control goes on without the window.
            Log.w(TAG, "Floating window: " + failure.getMessage());
            remove();
        }
    }

    private static void build(PhoneControlService service) {
        owner = service;
        atBottom = false;
        WindowManager windows = windows();
        int width = Math.min(service.getResources().getDisplayMetrics().widthPixels - dp(24), dp(420));

        stop = text(service, 14, Color.WHITE, true);
        stop.setText(R.string.overlay_stop);
        stop.setGravity(Gravity.CENTER);
        stop.setMinWidth(dp(56));
        stop.setMinHeight(dp(48));
        stop.setPadding(dp(14), 0, dp(14), 0);
        stop.setBackground(shape(Color.argb(230, 176, 44, 36), 14));
        stop.setOnClickListener(view -> stopPressed(service));
        stop.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int stopWidth = Math.min(stop.getMeasuredWidth(), width / 3);
        int stopHeight = stop.getMeasuredHeight();

        panel = new LinearLayout(service);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(dp(14), dp(10), stopWidth + dp(22), dp(10));
        panel.setBackground(shape(Color.argb(208, 12, 24, 18), 18));
        title = text(service, 12, Color.rgb(216, 241, 152), false);
        headline = text(service, 15, Color.WHITE, true);
        detail = text(service, 12, Color.argb(215, 255, 255, 255), false);
        for (TextView line : new TextView[] { title, headline, detail }) {
            line.setText(" ");
            panel.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        int height = Math.max(panel.getMeasuredHeight(), stopHeight + dp(16));

        panelLayout = layout(width, height, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        stopLayout = layout(stopWidth, stopHeight, 0);
        stopLayout.x = (width - stopWidth) / 2 - dp(10);
        position();
        windows.addView(panel, panelLayout);
        windows.addView(stop, stopLayout);
        applyVisibility();
    }

    private static WindowManager.LayoutParams layout(int width, int height, int flags) {
        WindowManager.LayoutParams layout = new WindowManager.LayoutParams(width, height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | flags,
            PixelFormat.TRANSLUCENT);
        layout.setTitle("Saplingagent floating window");
        return layout;
    }

    private static void position() {
        int edge = (atBottom ? Gravity.BOTTOM : Gravity.TOP) | Gravity.CENTER_HORIZONTAL;
        panelLayout.gravity = edge;
        stopLayout.gravity = edge;
        panelLayout.y = dp(8);
        stopLayout.y = dp(8) + (panelLayout.height - stopLayout.height) / 2;
    }

    private static void place() {
        position();
        windows().updateViewLayout(panel, panelLayout);
        windows().updateViewLayout(stop, stopLayout);
    }

    private static void applyVisibility() {
        int visibility = concealed > 0 ? View.INVISIBLE : View.VISIBLE;
        if (panel != null) panel.setVisibility(visibility);
        if (stop != null) stop.setVisibility(visibility);
    }

    private static void remove() {
        for (View view : new View[] { panel, stop }) {
            if (view == null) continue;
            // Android removes the windows itself when the accessibility service ends.
            try { windows().removeViewImmediate(view); }
            catch (RuntimeException gone) { Log.i(TAG, "Floating window already removed"); }
        }
        panel = null;
        stop = null;
        owner = null;
    }

    private static void stopPressed(PhoneControlService service) {
        STATE.stop();
        render();
        Toast.makeText(service, R.string.overlay_stopped, Toast.LENGTH_LONG).show();
        StandaloneService.stopAi();
    }

    private static WindowManager windows() {
        return (WindowManager) owner.getSystemService(AccessibilityService.WINDOW_SERVICE);
    }

    private static TextView text(Context context, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private static GradientDrawable shape(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private static int dp(int value) {
        return Math.round(value * owner.getResources().getDisplayMetrics().density);
    }
}
