package org.saplingagent.android;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The VPN as seen from the app's main process. Its methods may block; not for the main thread. */
final class ClashVpn {
    private static ClashVpn shared;
    private final Context context;
    private IBinder service;

    private ServiceConnection connection;

    private ClashVpn(Context context) { this.context = context; }

    /**
     * Without BIND_AUTO_CREATE this only finds a running service: it never starts or keeps it. Android
     * does not renew such a binding for the service's next process, so each look makes a new one.
     */
    private synchronized IBinder find() throws InterruptedException {
        if (exists()) return service;
        service = null;
        if (connection != null) context.unbindService(connection);
        ServiceConnection made = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder binder) { connected(this, binder); }
            @Override public void onServiceDisconnected(ComponentName name) { connected(this, null); }
        };
        connection = made;
        context.bindService(new Intent(context, ClashVpnService.class).setAction(ClashVpnService.CONTROL), made, 0);
        if (service == null) wait(300);
        return service;
    }

    static synchronized ClashVpn of(Context context) {
        if (shared == null) shared = new ClashVpn(context.getApplicationContext());
        return shared;
    }

    private synchronized void connected(ServiceConnection from, IBinder binder) {
        if (from != connection) return;
        service = binder;
        notifyAll();
    }

    static void start(Context context) { context.startForegroundService(new Intent(context, ClashVpnService.class)); }

    void stop() {
        if (exists()) context.startService(new Intent(context, ClashVpnService.class).setAction(ClashVpnService.STOP));
    }

    /** Whether the service was there at the last look: on, starting or stopping. Does not block. */
    synchronized boolean exists() { return service != null && service.isBinderAlive(); }

    /** {on, starting, profile?, problem?} */
    JSONObject state() throws JSONException {
        JSONObject state = new JSONObject().put("on", false).put("starting", false);
        try {
            JSONObject answer = new JSONObject(ask(new byte[0]));
            state.put("on", answer.getBoolean("on")).put("starting", !answer.getBoolean("on"));
            if (!answer.getString("profile").isEmpty()) state.put("profile", answer.getString("profile"));
        } catch (IOException off) {
            try {
                String problem = new String(Files.readAllBytes(ClashVpnService.problem(context).toPath()), StandardCharsets.UTF_8);
                if (!problem.isEmpty()) state.put("problem", problem);
            } catch (IOException none) {
                // It never failed.
            }
        }
        return state;
    }

    JSONArray groups() throws IOException, JSONException {
        return call(new JSONObject().put("action", "groups")).getJSONArray("result");
    }

    void select(String group, String name) throws IOException, JSONException {
        call(new JSONObject().put("action", "select").put("group", group).put("name", name));
    }

    /** Measures every server of the group; at most 8 seconds. */
    void test(String group) throws IOException, JSONException {
        call(new JSONObject().put("action", "test").put("group", group));
    }

    private JSONObject call(JSONObject request) throws IOException, JSONException {
        JSONObject answer = new JSONObject(ask(request.toString().getBytes(StandardCharsets.UTF_8)));
        if (answer.has("error")) throw new IOException(answer.getString("error"));
        return answer;
    }

    private String ask(byte[] request) throws IOException {
        IBinder binder;
        try {
            binder = find();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted.");
        }
        if (binder == null) throw new IOException("The VPN is off.");
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeByteArray(request);
            if (!binder.transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0)) throw new IOException("The VPN did not answer.");
            return new String(reply.createByteArray(), StandardCharsets.UTF_8);
        } catch (RemoteException ended) {
            throw new IOException("The VPN is off.");
        } finally {
            data.recycle();
            reply.recycle();
        }
    }
}
