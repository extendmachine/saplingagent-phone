package org.saplingagent.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.net.VpnService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** Import a Clash profile, turn the VPN on and off, and choose servers. */
public final class VpnActivity extends Activity {
    private static final int PICK = 1, ALLOW = 2;
    private static final int GREEN = Color.rgb(21, 62, 45), GREY = Color.rgb(96, 108, 96), RED = Color.rgb(170, 48, 36);

    private interface Work { void run() throws IOException, JSONException; }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService watcher = Executors.newSingleThreadExecutor();
    private ClashProfiles profiles;
    private ClashVpn vpn;
    private TextView status, problem;
    private Button power;
    private LinearLayout list, servers;
    private JSONObject state = new JSONObject();
    private String drawnGroups = "";
    private boolean visible, restart;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        profiles = new ClashProfiles(this);
        vpn = ClashVpn.of(this);
        int paper = Color.rgb(247, 249, 245);
        getWindow().setStatusBarColor(paper);
        getWindow().setNavigationBarColor(paper);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(16), dp(20), dp(28));
        page.addView(text(getString(R.string.vpn_title), 24, GREEN));
        status = text("", 16, GREY);
        page.addView(status);
        problem = text("", 14, RED);
        problem.setTextIsSelectable(true);
        page.addView(problem);
        power = button(page, "", view -> toggle());
        power.setBackgroundTintList(ColorStateList.valueOf(Color.rgb(216, 241, 152)));

        page.addView(heading(R.string.vpn_profiles));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        page.addView(list);
        button(page, getString(R.string.vpn_import_file), view -> pickFile());
        button(page, getString(R.string.vpn_import_link), view -> askLink());
        servers = new LinearLayout(this);
        servers.setOrientation(LinearLayout.VERTICAL);
        page.addView(servers);
        page.addView(text(getString(R.string.vpn_note), 13, GREY));
        button(page, getString(R.string.vpn_licenses), view -> showLicenses());
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(paper);
        scroll.addView(page);
        setContentView(scroll);
        drawProfiles();
        drawState();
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
        worker.shutdownNow();
        watcher.shutdownNow();
        super.onDestroy();
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            watcher.execute(() -> {
                JSONObject now = new JSONObject();
                JSONArray groups = new JSONArray();
                try {
                    now = vpn.state();
                    if (now.getBoolean("on")) groups = vpn.groups();
                } catch (IOException | JSONException changing) {
                    // It is starting or ending; the next look will tell.
                }
                JSONObject seen = now;
                JSONArray found = groups;
                handler.post(() -> {
                    if (!visible) return;
                    state = seen;
                    if (restart && !vpn.exists()) {
                        restart = false;
                        begin();
                    }
                    drawState();
                    drawGroups(found);
                    handler.removeCallbacks(poll);
                    handler.postDelayed(poll, 1_000);
                });
            });
        }
    };

    private void toggle() {
        if (vpn.exists()) {
            restart = false;
            vpn.stop();
        } else if (profiles.selected() == null) {
            toast(getString(R.string.vpn_no_profile));
        } else {
            begin();
        }
    }

    private void begin() {
        Intent consent = VpnService.prepare(this);
        if (consent == null) ClashVpn.start(this);
        else {
            try { startActivityForResult(consent, ALLOW); }
            catch (ActivityNotFoundException missing) { toast(getString(R.string.vpn_not_allowed)); }
        }
    }

    /** A running VPN keeps its old profile until it starts again. */
    private void profileChanged() {
        drawProfiles();
        if (!vpn.exists()) return;
        restart = profiles.selected() != null;
        vpn.stop();
    }

    private void drawState() {
        boolean on = state.optBoolean("on"), starting = state.optBoolean("starting") || restart;
        status.setText(on ? getString(R.string.vpn_on, state.optString("profile")) : getString(starting ? R.string.vpn_starting : R.string.vpn_off));
        String reason = on || starting ? "" : state.optString("problem");
        problem.setText(reason.isEmpty() ? "" : getString(R.string.vpn_problem, reason));
        problem.setVisibility(reason.isEmpty() ? View.GONE : View.VISIBLE);
        power.setText(on || starting ? R.string.vpn_turn_off : R.string.vpn_turn_on);
    }

    private void drawProfiles() {
        list.removeAllViews();
        List<ClashProfiles.Profile> all = profiles.all();
        ClashProfiles.Profile selected = profiles.selected();
        if (all.isEmpty()) list.addView(text(getString(R.string.vpn_empty), 14, GREY));
        for (ClashProfiles.Profile profile : all) {
            boolean used = selected != null && selected.id.equals(profile.id);
            button(list, (used ? "✓ " : "") + profile.name, view -> profileMenu(profile, used));
        }
    }

    private void profileMenu(ClashProfiles.Profile profile, boolean used) {
        java.util.List<String> names = new java.util.ArrayList<>();
        java.util.List<Work> actions = new java.util.ArrayList<>();
        if (!used) {
            names.add(getString(R.string.vpn_use));
            actions.add(() -> profiles.select(profile.id));
        }
        if (profile.link != null) {
            names.add(getString(R.string.vpn_update));
            actions.add(() -> profiles.update(profile));
        }
        names.add(getString(R.string.vpn_delete));
        actions.add(() -> profiles.delete(profile.id));
        new AlertDialog.Builder(this).setTitle(profile.name).setItems(names.toArray(new String[0]), (dialog, which) -> {
            if (which < names.size() - 1) { change(actions.get(which)); return; }
            new AlertDialog.Builder(this).setMessage(getString(R.string.vpn_delete_ask, profile.name))
                .setPositiveButton(R.string.vpn_delete, (again, yes) -> change(actions.get(which), used))
                .setNegativeButton(R.string.package_cancel, null).show();
        }).show();
    }

    private void change(Work work) { change(work, true); }

    private void change(Work work, boolean affectsVpn) {
        background(work, () -> { if (affectsVpn) profileChanged(); else drawProfiles(); });
    }

    private void drawGroups(JSONArray groups) {
        if (groups.toString().equals(drawnGroups)) return;
        drawnGroups = groups.toString();
        servers.removeAllViews();
        if (groups.length() > 0) servers.addView(heading(R.string.vpn_servers));
        for (int at = 0; at < groups.length(); at++) {
            JSONObject group = groups.optJSONObject(at);
            String now = group.optString("now");
            button(servers, group.optString("name") + "\n" + now + delay(group, now), view -> chooseServer(group));
        }
    }

    private static String delay(JSONObject group, String name) {
        JSONArray nodes = group.optJSONArray("nodes");
        for (int at = 0; nodes != null && at < nodes.length(); at++) {
            JSONObject node = nodes.optJSONObject(at);
            if (name.equals(node.optString("name"))) return node.optInt("delay") > 0 ? " · " + node.optInt("delay") + " ms" : "";
        }
        return "";
    }

    private void chooseServer(JSONObject group) {
        String name = group.optString("name");
        JSONArray nodes = group.optJSONArray("nodes");
        String[] labels = new String[nodes.length()];
        int current = -1;
        for (int at = 0; at < labels.length; at++) {
            String node = nodes.optJSONObject(at).optString("name");
            labels[at] = node + delay(group, node);
            if (node.equals(group.optString("now"))) current = at;
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(name)
            .setNeutralButton(R.string.vpn_test, (view, which) -> {
                toast(getString(R.string.vpn_testing));
                background(() -> vpn.test(name), () -> { });
            }).setNegativeButton(R.string.package_close, null);
        if (group.optBoolean("selectable")) dialog.setSingleChoiceItems(labels, current, (view, which) -> {
            view.dismiss();
            background(() -> vpn.select(name, nodes.optJSONObject(which).optString("name")), () -> { });
        });
        else dialog.setItems(labels, (view, which) -> toast(getString(R.string.vpn_automatic)));
        dialog.show();
    }

    private void pickFile() {
        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK); }
        catch (ActivityNotFoundException missing) { toast(String.valueOf(missing.getMessage())); }
    }

    private void askLink() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://");
        FrameLayout frame = new FrameLayout(this);
        frame.setPadding(dp(20), dp(8), dp(20), 0);
        frame.addView(input);
        new AlertDialog.Builder(this).setTitle(R.string.vpn_import_link).setView(frame)
            .setPositiveButton(R.string.vpn_add, (dialog, which) -> {
                toast(getString(R.string.vpn_downloading));
                String link = input.getText().toString();
                change(() -> profiles.addLink(link));
            }).setNegativeButton(R.string.package_cancel, null).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == ALLOW) {
            if (result == RESULT_OK) ClashVpn.start(this);
            else toast(getString(R.string.vpn_not_allowed));
        }
        if (request == PICK && result == RESULT_OK && data != null && data.getData() != null) {
            Uri file = data.getData();
            change(() -> {
                try (InputStream source = getContentResolver().openInputStream(file)) {
                    if (source == null) throw new IOException(getString(R.string.vpn_not_clash));
                    profiles.add(ClashProfiles.read(source), fileName(file), null);
                } catch (SecurityException denied) {
                    throw new IOException(denied.getMessage());
                }
            });
        }
    }

    private String fileName(Uri file) {
        try (Cursor row = getContentResolver().query(file, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (row != null && row.moveToFirst() && !row.isNull(0)) return row.getString(0).replaceAll("(?i)\\.(ya?ml|txt)$", "");
        } catch (RuntimeException unnamed) {
            // Some file apps give no name.
        }
        return null;
    }

    private void showLicenses() {
        String[] texts = new String[1];
        background(() -> {
            try (InputStream source = getAssets().open("licenses.txt")) { texts[0] = new String(ClashProfiles.read(source), StandardCharsets.UTF_8); }
        }, () -> {
            TextView view = text(texts[0], 11, GREY);
            view.setPadding(dp(16), dp(8), dp(16), dp(8));
            ScrollView scroll = new ScrollView(this);
            scroll.addView(view);
            new AlertDialog.Builder(this).setTitle(R.string.vpn_licenses).setView(scroll).setPositiveButton(R.string.package_close, null).show();
        });
    }

    private void background(Work work, Runnable done) {
        try {
            worker.execute(() -> {
                String failure = null;
                try { work.run(); }
                catch (IOException | JSONException failed) { failure = failed.getMessage() == null ? failed.getClass().getSimpleName() : failed.getMessage(); }
                String message = failure;
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (message == null) done.run();
                    else new AlertDialog.Builder(this).setMessage(message).setPositiveButton(R.string.package_close, null).show();
                });
            });
        } catch (RejectedExecutionException closed) {
            // The page is gone.
        }
    }

    private TextView heading(int text) {
        TextView made = text(getString(text), 18, GREEN);
        made.setPadding(0, dp(20), 0, dp(4));
        return made;
    }

    private TextView text(String value, int size, int color) {
        TextView made = new TextView(this);
        made.setText(value);
        made.setTextSize(size);
        made.setTextColor(color);
        made.setPadding(0, dp(4), 0, dp(4));
        return made;
    }

    private Button button(ViewGroup parent, String text, View.OnClickListener action) {
        Button made = new Button(this);
        made.setText(text);
        made.setAllCaps(false);
        made.setOnClickListener(action);
        parent.addView(made, new LinearLayout.LayoutParams(-1, -2));
        return made;
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
