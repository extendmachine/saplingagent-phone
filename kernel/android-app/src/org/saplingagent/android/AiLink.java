package org.saplingagent.android;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Keeps the link to the AI server up while the project runs. "Connected" always means that the
 * server answered through the link. Methods that ask the link's process may block.
 */
final class AiLink {
    enum State { OFF, CONNECTING, CONNECTED, FAILED }

    private static final String TAG = "SaplingagentAccount";
    private static final int[] RETRY_SECONDS = { 5, 15, 30, 60 };
    private static AiLink shared;

    private final Context context;
    private final Object signal = new Object();
    private final Object connectLock = new Object();
    private ServiceConnection connection;
    private IBinder service;
    private Thread monitor;
    private JSONArray lines;
    private String privateKey;
    private int port, line;
    private boolean woken;
    private volatile State state = State.OFF;

    private AiLink(Context context) {
        this.context = context;
        context.getSystemService(ConnectivityManager.class).registerNetworkCallback(new NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) { check(); }
                @Override public void onLost(Network network) { check(); }
            });
    }

    static synchronized AiLink of(Context context) {
        if (shared == null) shared = new AiLink(context.getApplicationContext());
        return shared;
    }

    State state() { return state; }

    synchronized String lineName() {
        JSONObject used = lines == null ? null : lines.optJSONObject(line);
        return used == null ? "" : used.optString("name");
    }

    JSONObject newKeys() throws IOException {
        try { return new JSONObject(ask(new JSONObject().put("action", "keys"))).getJSONObject("result"); }
        catch (JSONException impossible) { throw new IOException(impossible); }
    }

    /**
     * Opens the link, first over the line used last, and returns its local port: the wanted one unless
     * another program has it. The server has not answered yet; see {@link #await}.
     */
    int open(JSONArray lines, String privateKey, int wanted) throws IOException {
        if (lines.length() == 0) throw new IOException(context.getString(R.string.account_no_line));
        synchronized (this) {
            this.lines = lines;
            this.privateKey = privateKey;
            String last = context.getSharedPreferences("android-app", Context.MODE_PRIVATE).getString("ai-line", "");
            line = 0;
            for (int at = 0; at < lines.length(); at++) if (last.equals(lines.optJSONObject(at).optString("id"))) line = at;
            state = State.CONNECTING;
            port = wanted;
        }
        try {
            connect();
        } catch (IOException taken) {
            if (wanted == 0) throw taken;
            synchronized (this) { port = 0; }
            connect();
        }
        synchronized (this) {
            if (this.lines != lines) throw new IOException(context.getString(R.string.account_link_failed));
            if (monitor == null) {
                monitor = new Thread(this::watch, "ai-link");
                monitor.setDaemon(true);
                monitor.start();
            } else {
                check();
            }
            return port;
        }
    }

    private void connect() throws IOException {
        synchronized (connectLock) {
            JSONArray usedLines;
            JSONObject node;
            String usedKey;
            int usedPort;
            synchronized (this) {
                if (lines == null) return;
                usedLines = lines;
                node = lines.optJSONObject(line);
                usedKey = privateKey;
                usedPort = port;
            }
            try {
                String endpoint = node.getString("endpoint");
                int split = endpoint.lastIndexOf(':');
                // The core has no name resolution of its own here; Android's follows the current network.
                InetAddress address = InetAddress.getByName(endpoint.substring(0, split));
                String host = address.getHostAddress();
                if (address instanceof java.net.Inet6Address) host = "[" + host + "]";
                JSONObject request = new JSONObject().put("action", "link").put("link", new JSONObject()
                    .put("port", usedPort).put("privateKey", usedKey).put("address", node.getString("address"))
                    .put("publicKey", node.getString("server_public_key")).put("endpoint", host + endpoint.substring(split))
                    .put("target", node.getString("target")).put("mtu", node.optInt("mtu", 1380))
                    .put("keepalive", node.optInt("persistent_keepalive", 25)));
                synchronized (this) { if (lines != usedLines) return; }
                int opened = new JSONObject(ask(request)).getInt("result");
                synchronized (this) { if (lines == usedLines) port = opened; }
            } catch (JSONException | RuntimeException wrong) {
                throw new IOException(context.getString(R.string.account_no_line));
            }
        }
    }

    /** Waits until the server answers through the link; false when it does not within that time. */
    boolean await(long limit) throws InterruptedException {
        long until = SystemClock.elapsedRealtime() + limit;
        synchronized (signal) {
            while (state != State.CONNECTED) {
                long left = until - SystemClock.elapsedRealtime();
                if (left <= 0) return false;
                signal.wait(left);
            }
        }
        return true;
    }

    /** Looks at the link now instead of at the next interval. */
    void check() {
        synchronized (signal) {
            woken = true;
            signal.notifyAll();
        }
    }

    void close() {
        ServiceConnection old;
        synchronized (this) {
            lines = null;
            privateKey = null;
            monitor = null;
            state = State.OFF;
            old = connection;
            connection = null;
            service = null;
            notifyAll();
        }
        check();
        if (old != null) context.unbindService(old);
    }

    private void watch() {
        int failures = 0;
        try {
            while (active()) {
                boolean before = state == State.CONNECTED;
                boolean answered = answers();
                // One lost check is not yet a lost link: a new one would end a running AI answer.
                if (!answered && before && active()) answered = answers();
                if (!active()) return;
                if (answered) {
                    if (!before) {
                        Log.i(TAG, "AI link connected");
                        remember();
                    }
                    failures = 0;
                    become(State.CONNECTED);
                    boolean idle = StandaloneService.backgroundSince != 0 && !StandaloneService.aiActive;
                    pause(idle ? 300_000 : 30_000);
                    continue;
                }
                if (before) {
                    // It worked a moment ago: the same line again, before any other.
                    become(State.CONNECTING);
                } else {
                    failures++;
                    int count = next();
                    boolean all = failures % count == 0;
                    become(all ? State.FAILED : State.CONNECTING);
                    // Not a passing gap: the server may have new lines, or may have to register this phone again.
                    if (failures == 2 * count) Account.of(context).update();
                    if (all) pause(RETRY_SECONDS[Math.min(failures / count, RETRY_SECONDS.length) - 1] * 1_000L);
                }
                try { connect(); }
                catch (IOException failure) { Log.w(TAG, "AI link: " + failure.getMessage()); }
            }
        } catch (InterruptedException ended) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized boolean active() { return monitor == Thread.currentThread() && lines != null; }

    private void become(State next) {
        synchronized (this) { if (active()) state = next; }
        synchronized (signal) { signal.notifyAll(); }
    }

    private void pause(long time) throws InterruptedException {
        long until = SystemClock.elapsedRealtime() + time;
        synchronized (signal) {
            for (long left = time; left > 0 && !woken; left = until - SystemClock.elapsedRealtime()) signal.wait(left);
            woken = false;
        }
    }

    /** Moves on to the next line and returns how many there are. */
    private synchronized int next() {
        if (lines == null) return 1;
        line = (line + 1) % lines.length();
        return lines.length();
    }

    private synchronized void remember() {
        if (lines != null) context.getSharedPreferences("android-app", Context.MODE_PRIVATE).edit()
            .putString("ai-line", lines.optJSONObject(line).optString("id")).apply();
    }

    private boolean answers() {
        int local;
        synchronized (this) { local = port; }
        if (local == 0) return false;
        HttpURLConnection request = null;
        try {
            request = (HttpURLConnection) new URL("http://127.0.0.1:" + local + "/health").openConnection(java.net.Proxy.NO_PROXY);
            request.setConnectTimeout(2_000);
            request.setReadTimeout(8_000);
            request.setInstanceFollowRedirects(false);
            request.setRequestProperty("Connection", "close");
            return request.getResponseCode() == 200;
        } catch (IOException | RuntimeException silent) {
            return false;
        } finally {
            if (request != null) request.disconnect();
        }
    }

    private String ask(JSONObject request) throws IOException {
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeByteArray(request.toString().getBytes(StandardCharsets.UTF_8));
            bound().transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0);
            String answer = new String(reply.createByteArray(), StandardCharsets.UTF_8);
            JSONObject result = new JSONObject(answer);
            if (result.has("error")) throw new IOException(result.getString("error"));
            return answer;
        } catch (RemoteException | JSONException | NullPointerException ended) {
            throw new IOException(context.getString(R.string.account_link_failed));
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private synchronized IBinder bound() throws IOException {
        if (service != null && service.isBinderAlive()) return service;
        if (connection == null) {
            ServiceConnection made = new ServiceConnection() {
                @Override public void onServiceConnected(ComponentName name, IBinder binder) { connected(this, binder); }
                @Override public void onServiceDisconnected(ComponentName name) { connected(this, null); }
            };
            connection = made;
            context.bindService(new Intent(context, AiLinkService.class), made, Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);
        }
        ServiceConnection active = connection;
        try {
            long until = SystemClock.elapsedRealtime() + 10_000;
            for (long left = 10_000; service == null && connection == active && left > 0; left = until - SystemClock.elapsedRealtime()) wait(left);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        if (service == null || connection != active) throw new IOException(context.getString(R.string.account_link_failed));
        return service;
    }

    private synchronized void connected(ServiceConnection from, IBinder binder) {
        if (from != connection) return;
        service = binder;
        notifyAll();
        // The process ended: the monitor opens the link again in the new one.
        if (binder == null) check();
    }
}
