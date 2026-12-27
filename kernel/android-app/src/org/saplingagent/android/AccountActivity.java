package org.saplingagent.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** Sign in to get the AI ready to use, or go on with an own API key; later the account's state. */
public final class AccountActivity extends Activity {
    private static final int GREEN = Color.rgb(21, 62, 45), GREY = Color.rgb(96, 108, 96), RED = Color.rgb(170, 48, 36);

    private interface Work { void run() throws IOException, InterruptedException; }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService watcher = Executors.newSingleThreadExecutor();
    private Account account;
    private LinearLayout page;
    private TextView message, link;
    private EditText email, password;
    private boolean busy, visible;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        account = Account.of(this);
        int paper = Color.rgb(247, 249, 245);
        getWindow().setStatusBarColor(paper);
        getWindow().setNavigationBarColor(paper);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(28), dp(24), dp(28));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(paper);
        scroll.addView(page);
        setContentView(scroll);
        draw();
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        handler.post(poll);
    }

    @Override protected void onStop() {
        visible = false;
        handler.removeCallbacks(poll);
        super.onStop();
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        watcher.shutdownNow();
        super.onDestroy();
    }

    /** Before a decision there is nothing behind this page to go back to. */
    @Override public void onBackPressed() {
        if (busy) return;
        if (account.undecided()) moveTaskToBack(true);
        else super.onBackPressed();
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            try {
                watcher.execute(() -> {
                    AiLink ai = AiLink.of(AccountActivity.this);
                    AiLink.State state = ai.state();
                    String line = ai.lineName();
                    handler.post(() -> {
                        if (!visible) return;
                        if (link != null) link.setText(describe(state, line));
                        handler.removeCallbacks(poll);
                        handler.postDelayed(poll, 1_000);
                    });
                });
            } catch (RejectedExecutionException closed) {
                // The page is closing.
            }
        }
    };

    private String describe(AiLink.State state, String line) {
        switch (state) {
            case CONNECTED: return getString(R.string.account_connected, line);
            case CONNECTING: return getString(R.string.account_connecting);
            case FAILED: return getString(R.string.account_unreachable);
            default: return getString(R.string.account_link_off);
        }
    }

    private void draw() {
        page.removeAllViews();
        link = null;
        if (account.ready()) drawAccount(); else drawSignIn();
    }

    private void drawSignIn() {
        page.addView(text(getString(R.string.account_sign_in_title), 26, GREEN));
        page.addView(text(getString(R.string.account_intro), 15, GREY));
        email = field(R.string.account_email, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, View.AUTOFILL_HINT_EMAIL_ADDRESS);
        email.setText(account.text("email"));
        password = field(R.string.account_password, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, View.AUTOFILL_HINT_PASSWORD);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE);
        password.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            signIn();
            return true;
        });
        message = text("", 15, RED);
        page.addView(message);
        Button go = button(getString(R.string.account_sign_in), view -> signIn());
        go.setBackgroundTintList(ColorStateList.valueOf(Color.rgb(216, 241, 152)));
        button(getString(R.string.account_skip), view -> {
            account.skip(true);
            finish();
        });
        page.addView(text(getString(R.string.account_private), 13, GREY));
    }

    private void signIn() {
        // Chinese keyboards turn "." and "@" into full-width characters, also in an email field.
        String name = java.text.Normalizer.normalize(email.getText(), java.text.Normalizer.Form.NFKC)
            .replace('\u3002', '.').replaceAll("\\s", ""), secret = password.getText().toString();
        if (!name.contentEquals(email.getText())) email.setText(name);
        if (name.isEmpty() || secret.isEmpty()) {
            say(getString(R.string.account_fill_in), RED);
            return;
        }
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(name).matches()) {
            say(getString(R.string.account_bad_email), RED);
            return;
        }
        String[] second = new String[1];
        background(R.string.account_signing_in, () -> second[0] = account.signIn(name, secret), () -> {
            if (second[0] == null) prepare();
            else askCode(name, second[0]);
        });
    }

    private void askCode(String name, String token) {
        EditText code = new EditText(this);
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        code.setHint(R.string.account_code);
        FrameLayout frame = new FrameLayout(this);
        frame.setPadding(dp(20), dp(8), dp(20), 0);
        frame.addView(code);
        new AlertDialog.Builder(this).setTitle(R.string.account_code_title).setView(frame).setCancelable(false)
            .setPositiveButton(R.string.account_sign_in, (dialog, which) ->
                background(R.string.account_signing_in, () -> account.confirm(name, token, code.getText().toString().trim()), this::prepare))
            .setNegativeButton(R.string.package_cancel, (dialog, which) -> say("", GREY)).show();
    }

    /** Signed in: gets the AI access, opens the link and assigns the AI. */
    private void prepare() {
        background(R.string.account_preparing, () -> {
            account.fetch();
            account.openLink();
            // Not reaching the server yet does not undo the sign-in; the link keeps trying.
            AiLink link = AiLink.of(this);
            if (link.state() != AiLink.State.OFF) link.await(20_000);
            account.prepareAi();
        }, () -> {
            restartProject();
            if (AiLink.of(this).state() == AiLink.State.FAILED || AiLink.of(this).state() == AiLink.State.CONNECTING) draw();
            else finish();
        });
    }

    private void drawAccount() {
        page.addView(text(getString(R.string.account_title), 26, GREEN));
        page.addView(text(account.text("email"), 17, GREEN));
        link = text("", 16, GREY);
        page.addView(link);
        String balance = account.text("balance");
        if (!balance.isEmpty()) page.addView(text(getString(R.string.account_balance, String.format(Locale.ROOT, "%.2f", Double.parseDouble(balance))), 15, GREY));
        message = text("", 15, RED);
        page.addView(message);
        Button open = button(getString(R.string.account_use), view -> finish());
        open.setBackgroundTintList(ColorStateList.valueOf(Color.rgb(216, 241, 152)));
        button(getString(R.string.account_refresh), view -> background(R.string.account_checking, () -> {
            account.fetch();
            account.openLink();
            AiLink.of(this).await(20_000);
            account.prepareAi();
        }, () -> {
            // A running AI task goes on; the change then follows at the next start.
            if (account.assignment() != null && !StandaloneService.aiActive) restartProject();
            draw();
        }));
        button(getString(R.string.account_devices), view -> showDevices(null));
        button(getString(R.string.account_sign_out), view -> new AlertDialog.Builder(this).setMessage(R.string.account_sign_out_ask)
            .setPositiveButton(R.string.account_sign_out, (dialog, which) -> background(R.string.account_signing_out, account::signOut, () -> {
                restartProject();
                draw();
            })).setNegativeButton(R.string.package_cancel, null).show());
        page.addView(text(getString(R.string.account_private), 13, GREY));
    }

    /** The project reads its AI settings when it starts; MainActivity starts it again. */
    private void restartProject() {
        if (StandaloneService.phase == StandaloneService.Phase.STOPPED) return;
        StandaloneService.restartWanted = true;
        stopService(new android.content.Intent(this, StandaloneService.class));
    }

    private void showDevices(Runnable afterRemoval) {
        JSONArray[] found = new JSONArray[1];
        background(R.string.account_checking, () -> found[0] = account.devices(), () -> {
            say("", GREY);
            java.util.List<JSONObject> items = new java.util.ArrayList<>();
            java.util.List<String> labels = new java.util.ArrayList<>();
            for (int at = 0; at < found[0].length(); at++) {
                JSONObject device = found[0].optJSONObject(at);
                if (device == null) continue;
                items.add(device);
                labels.add(device.optString("name", "?") + " · " + device.optString("platform")
                    + (account.isThisDevice(device) ? " · " + getString(R.string.account_this_device) : ""));
            }
            String[] names = labels.toArray(new String[0]);
            new AlertDialog.Builder(this).setTitle(afterRemoval == null ? R.string.account_devices : R.string.account_too_many)
                .setItems(names, (dialog, which) -> removeDevice(items.get(which), names[which], afterRemoval))
                .setNegativeButton(R.string.package_close, null).show();
        });
    }

    private void removeDevice(JSONObject device, String name, Runnable afterRemoval) {
        if (account.isThisDevice(device)) {
            say(getString(R.string.account_own_device), GREY);
            return;
        }
        new AlertDialog.Builder(this).setMessage(getString(R.string.account_remove_ask, name))
            .setPositiveButton(R.string.vpn_delete, (dialog, which) -> background(R.string.account_checking,
                () -> account.removeDevice(device.optLong("id")), () -> {
                    if (afterRemoval == null) showDevices(null); else afterRemoval.run();
                })).setNegativeButton(R.string.package_cancel, null).show();
    }

    private void background(int doing, Work work, Runnable done) {
        if (busy) return;
        busy(true);
        say(getString(doing), GREY);
        try {
            worker.execute(() -> {
                IOException failure = null;
                try { work.run(); }
                catch (IOException failed) { failure = failed; }
                catch (InterruptedException ended) { return; }
                IOException problem = failure;
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy(false);
                    if (problem == null) {
                        say("", GREY);
                        done.run();
                    } else {
                        failed(problem);
                    }
                });
            });
        } catch (RejectedExecutionException closed) {
            // The page is gone.
        }
    }

    private void failed(IOException problem) {
        String reason = problem instanceof Account.Refused ? ((Account.Refused) problem).reason : null;
        say(explain(problem, reason), RED);
        if (Account.DEVICE_LIMIT.equals(reason)) showDevices(this::prepare);
    }

    private String explain(IOException problem, String reason) {
        if (reason == null) return problem instanceof java.net.UnknownHostException || problem instanceof java.net.SocketException
            || problem instanceof java.net.SocketTimeoutException || problem instanceof javax.net.ssl.SSLException
            ? getString(R.string.account_no_network) : String.valueOf(problem.getMessage());
        switch (reason) {
            case "INVALID_CREDENTIALS": return getString(R.string.account_wrong_password);
            case "USER_NOT_ACTIVE": return getString(R.string.account_disabled);
            case Account.EXPIRED: return getString(R.string.account_expired);
            case Account.DEVICE_LIMIT: return getString(R.string.account_too_many);
            case "NO_LINE": return getString(R.string.account_no_line);
            default:
                if (reason.contains("CAPTCHA") || reason.contains("TURNSTILE")) return getString(R.string.account_captcha);
                if (((Account.Refused) problem).status == 429) return getString(R.string.account_too_often);
                return getString(R.string.account_refused, reason.isEmpty() ? problem.getMessage() : reason);
        }
    }

    private void busy(boolean now) {
        busy = now;
        for (int at = 0; at < page.getChildCount(); at++) {
            View child = page.getChildAt(at);
            if (child instanceof Button || child instanceof EditText) child.setEnabled(!now);
        }
    }

    private void say(String text, int color) {
        message.setText(text);
        message.setTextColor(color);
    }

    private EditText field(int hint, int type, String autofill) {
        EditText made = new EditText(this);
        made.setHint(hint);
        // This order: a later setSingleLine would show the password in clear.
        made.setSingleLine(true);
        made.setInputType(type);
        made.setTextSize(17);
        made.setAutofillHints(autofill);
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, -2);
        space.topMargin = dp(10);
        page.addView(made, space);
        return made;
    }

    private TextView text(String value, int size, int color) {
        TextView made = new TextView(this);
        made.setText(value);
        made.setTextSize(size);
        made.setTextColor(color);
        made.setPadding(0, dp(5), 0, dp(5));
        return made;
    }

    private Button button(String text, View.OnClickListener action) {
        Button made = new Button(this);
        made.setText(text);
        made.setAllCaps(false);
        made.setOnClickListener(action);
        page.addView(made, new LinearLayout.LayoutParams(-1, -2));
        return made;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
