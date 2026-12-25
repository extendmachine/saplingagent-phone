package org.saplingagent.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.VpnService;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The VPN that runs the user's Clash profile. It has its own process, which ends with it, so every
 * start is a fresh core and a failure of the core leaves the project and the AI running.
 * This app is not left out of the VPN: its AI and command line use it like every other app.
 */
public final class ClashVpnService extends VpnService {
    static final String STOP = "org.saplingagent.android.STOP_VPN";
    static final String CONTROL = "org.saplingagent.android.VPN_CONTROL";
    private static final String TAG = "SaplingagentVpn";
    private static final String CHANNEL = "vpn";
    private static final int NOTIFICATION = 2;
    // The same addresses as in clash/core/clash.go.
    private static final String ADDRESS = "198.18.0.1", DNS = "198.18.0.2", ADDRESS6 = "fdfe:dcba:9876::1";
    static volatile ClashVpnService current;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile String profile;
    private volatile boolean on;
    private boolean started;
    private ConnectivityManager.NetworkCallback networks;

    /** Whether these are the properties of this app's own VPN. */
    static boolean isOurs(LinkProperties link) {
        if (link == null) return false;
        for (InetAddress server : link.getDnsServers()) if (DNS.equals(server.getHostAddress())) return true;
        return false;
    }

    /** Why the VPN last failed to start; empty after a start that worked. */
    static File problem(android.content.Context context) { return new File(context.getFilesDir(), "clash/problem.txt"); }

    @Override public void onCreate() {
        super.onCreate();
        current = this;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            end();
            return START_NOT_STICKY;
        }
        startForeground(NOTIFICATION, notification());
        if (!started) {
            started = true;
            worker.execute(this::connect);
        }
        return START_NOT_STICKY;
    }

    private void connect() {
        try {
            record("");
            ClashProfiles profiles = new ClashProfiles(this);
            ClashProfiles.Profile selected = profiles.selected();
            if (selected == null) throw new IOException(getString(R.string.vpn_no_profile));
            profile = selected.name;
            getSystemService(NotificationManager.class).notify(NOTIFICATION, notification());
            ClashCore.ask(new JSONObject().put("action", "prepare").put("home", profiles.home().getPath()).put("profile", profiles.text(selected)));
            Builder builder = new Builder().setSession(selected.name).setMtu(1500).setBlocking(false)
                .addAddress(ADDRESS, 30).addRoute("0.0.0.0", 0)
                .addAddress(ADDRESS6, 126).addRoute("::", 0).addDnsServer(DNS);
            if (Build.VERSION.SDK_INT >= 29) builder.setMetered(false);
            ParcelFileDescriptor tunnel = builder.establish();
            if (tunnel == null) throw new IOException(getString(R.string.vpn_not_allowed));
            ClashCore.ask(new JSONObject().put("action", "run").put("descriptor", tunnel.detachFd()));
            watchNetworks();
            on = true;
            Log.i(TAG, "VPN on");
        } catch (IOException | JSONException | RuntimeException | LinkageError failure) {
            Log.w(TAG, "VPN failed: " + failure.getClass().getSimpleName());
            record(failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
            end();
        }
    }

    /** Connections of a network the phone has left would hang until they time out. */
    private void watchNetworks() {
        networks = new ConnectivityManager.NetworkCallback() {
            private Network first;
            @Override public void onAvailable(Network network) {
                if (first != null && !network.equals(first)) moved();
                first = network;
            }
            @Override public void onLost(Network network) {
                if (network.equals(first)) moved();
            }
        };
        // A request leaves out VPNs unless told otherwise.
        getSystemService(ConnectivityManager.class).registerNetworkCallback(new NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), networks);
    }

    private void moved() { ClashCore.raw("{\"action\":\"network\"}".getBytes(StandardCharsets.UTF_8)); }

    private void record(String text) {
        try {
            Files.createDirectories(problem(this).getParentFile().toPath());
            Files.write(problem(this).toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) { }
    }

    @Override public void onRevoke() { end(); }

    /** The end of the process also takes the VPN interface down, whatever state the core is in. */
    private void end() {
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        Log.i(TAG, "VPN off");
        new Thread(() -> {
            if (on) ClashCore.raw("{\"action\":\"stop\"}".getBytes(StandardCharsets.UTF_8));
            Process.killProcess(Process.myPid());
        }, "vpn-end").start();
    }

    @Override public void onDestroy() {
        super.onDestroy();
        Process.killProcess(Process.myPid());
    }

    @Override public IBinder onBind(Intent intent) {
        return intent != null && CONTROL.equals(intent.getAction()) ? control : super.onBind(intent);
    }

    /** Questions from the app's main process, see {@link ClashVpn}. The service is not exported. */
    private final Binder control = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
            if (code != FIRST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags);
            if (Binder.getCallingUid() != Process.myUid()) throw new SecurityException("Only this app.");
            byte[] request = data.createByteArray();
            if (request.length > 0) reply.writeByteArray(on ? ClashCore.raw(request) : "{\"error\":\"The VPN is off.\"}".getBytes(StandardCharsets.UTF_8));
            else reply.writeByteArray(("{\"on\":" + on + ",\"profile\":" + JSONObject.quote(profile == null ? "" : profile) + "}").getBytes(StandardCharsets.UTF_8));
            return true;
        }
    };

    private Notification notification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.vpn_title), NotificationManager.IMPORTANCE_LOW));
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 2, new Intent(this, VpnActivity.class), flags);
        PendingIntent stop = PendingIntent.getService(this, 3, new Intent(this, ClashVpnService.class).setAction(STOP), flags);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_sapling)
            .setContentTitle(getString(R.string.vpn_title)).setContentText(profile)
            .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true)
            .addAction(new Notification.Action.Builder(null, getString(R.string.vpn_turn_off), stop).build()).build();
    }
}
