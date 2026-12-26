package org.saplingagent.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.ComponentCallbacks2;
import android.os.IBinder;
import android.os.SystemClock;
import android.os.PowerManager;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class StandaloneService extends Service {
    enum Phase { STOPPED, PREPARING, RUNNING, FAILED }

    private static final String STOP = "org.saplingagent.android.STOP_LOCAL_PROJECT";
    private static final String CHANNEL = "local-project";
    private static final String TAG = "SaplingagentLocal";
    private static final int NOTIFICATION = 1;
    private static final long CHECK_INTERVAL_MS = 5_000;
    /** While the AI operates the phone: the floating window should close soon after it finishes. */
    private static final long WATCH_INTERVAL_MS = 1_000;
    // Renewed on every confirmed active report; bounds the hold if the runtime stops answering.
    private static final long AI_HOLD_MS = 10 * 60_000L;
    private static final long BRIEF_HOLD_MS = 15_000;
    // Everything stops after this long in the background with no AI running, unless the
    // user turned on "Keep running" on the settings page.
    static final long BACKGROUND_STOP_MS = 30 * 60_000L;
    static final String KEEP_RESIDENT = "keep-resident";
    /** 0 while the app is on screen, otherwise when it left the screen (elapsedRealtime). */
    static volatile long backgroundSince;
    /** Set when the background stop ended the project, so reopening the app starts it again. */
    static volatile boolean idleStopped;
    /** Set when the account page stopped the project so that it starts with other AI settings. */
    static volatile boolean restartWanted;
    static volatile boolean aiActive;
    private static final Object PREPARATION = new Object();
    private static final Object SIGNAL = new Object();
    static volatile Phase phase = Phase.STOPPED;
    private static volatile StandaloneService current;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService monitor = Executors.newSingleThreadExecutor();
    private final ExecutorService reporter = Executors.newSingleThreadExecutor();
    private final Object lifecycle = new Object();
    private volatile boolean stopping;
    private boolean scheduled;
    private Process process;
    private PowerManager.WakeLock aiWake;
    private PowerManager.WakeLock briefWake;
    private PhoneBridge phoneBridge;

    @Override public void onCreate() {
        super.onCreate();
        PowerManager power = getSystemService(PowerManager.class);
        aiWake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Saplingagent:AiRunning");
        aiWake.setReferenceCounted(false);
        briefWake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Saplingagent:AiCheck");
        briefWake.setReferenceCounted(false);
        current = this;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(NOTIFICATION, notification());
        if (!scheduled) {
            scheduled = true;
            phase = Phase.PREPARING;
            StartupLog.lastFailure = null;
            worker.execute(() -> runProject());
        }
        return START_NOT_STICKY;
    }

    /**
     * Called when the app leaves the screen (for example when the display turns off).
     * Keeps the CPU awake briefly so the monitor can confirm whether AI is still running
     * before the device suspends, then takes the AI lock if needed.
     */
    static void checkBeforeSuspend() {
        StandaloneService service = current;
        if (service == null || service.stopping) return;
        service.briefWake.acquire(BRIEF_HOLD_MS);
        synchronized (SIGNAL) { SIGNAL.notifyAll(); }
    }

    static boolean keepResident(android.content.Context context) {
        return context.getSharedPreferences("android-app", MODE_PRIVATE).getBoolean(KEEP_RESIDENT, false);
    }

    /** The app came on screen or left it; the runtime shortens idle times while hidden. */
    static void appVisible(boolean visible) {
        backgroundSince = visible ? 0 : Math.max(1, SystemClock.elapsedRealtime());
        PhoneOverlay.appOnScreen(visible);
        report(visible ? "foreground" : "background");
    }

    static void report(String state) {
        StandaloneService service = current;
        if (service == null || service.stopping) return;
        try { service.reporter.execute(() -> postActivity(service, state)); }
        catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // Memory pressure (not merely the UI hiding): stop sleeping-capable services now.
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
            || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) report("trim");
    }

    private Notification notification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
            getString(R.string.local_running), NotificationManager.IMPORTANCE_LOW));
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), flags);
        PendingIntent stop = PendingIntent.getService(this, 1,
            new Intent(this, StandaloneService.class).setAction(STOP), flags);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_sapling)
            .setContentTitle(getApplicationInfo().loadLabel(getPackageManager())).setContentText(getString(R.string.local_running))
            .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true)
            .addAction(new Notification.Action.Builder(null, getString(R.string.local_stop), stop).build()).build();
    }

    private void runProject() {
        PowerManager power = getSystemService(PowerManager.class);
        PowerManager.WakeLock wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Saplingagent:LocalStart");
        try {
            wake.acquire(5 * 60_000L);
            synchronized (PREPARATION) {
                if (stopping) return;
                // A previous stop may still be finishing; starting beside it would only find it and exit.
                LinuxRuntime.end();
                if (stopping) return;
                startPhoneBridge();
                StandaloneRuntime runtime = new StandaloneRuntime(this);
                ProcessBuilder command = runtime.prepare();
                assignAi(runtime);
                synchronized (lifecycle) {
                    if (stopping) return;
                    process = command.start();
                    phase = Phase.RUNNING;
                }
            }
            monitor.execute(this::watchAi);
            Thread update = new Thread(Account.of(this)::update, "account-update");
            update.setDaemon(true);
            update.start();
            int code = process.waitFor();
            if (code != 0 && !stopping) throw new IOException("Linux runtime exited with code " + code);
        } catch (IOException | InterruptedException | RuntimeException failure) {
            if (!stopping) {
                phase = Phase.FAILED;
                String message = StartupLog.describe(failure);
                StartupLog.lastFailure = message;
                StartupLog.append(this, "FAILED: " + message);
                Log.w(TAG, "Local runtime: " + message);
            }
        } finally {
            if (wake.isHeld()) wake.release();
            stopSelf();
        }
    }

    /** Opens the signed-in user's link and puts the assigned AI into the project's settings when it changed. */
    private void assignAi(StandaloneRuntime runtime) throws InterruptedException {
        Account account = Account.of(this);
        try {
            account.openLink();
        } catch (IOException | RuntimeException failure) {
            StartupLog.append(this, "AI link: " + StartupLog.describe(failure));
        }
        try {
            if (account.ready()) runtime.addAccountEngine();
        } catch (IOException | RuntimeException failure) {
            // The project then downloads the engine itself.
            StartupLog.append(this, "AI engine: " + StartupLog.describe(failure));
        }
        try {
            account.readdress();
            JSONObject assignment = account.assignment();
            if (assignment == null) return;
            StartupLog.append(this, "Setting up the AI of the account");
            JSONObject done = runtime.assignAi(assignment);
            account.assigned(done.optString("id"), done.optInt("left") == 0);
        } catch (IOException | RuntimeException failure) {
            // The project still starts; the next start tries again.
            StartupLog.append(this, "AI of the account: " + StartupLog.describe(failure));
        }
    }

    /** Lets the project's MCP tools reach phone control; the project still runs if this fails. */
    private void startPhoneBridge() {
        StandaloneRuntime.clearPhoneBridgePort(this);
        PhoneBridge bridge = null;
        try {
            bridge = new PhoneBridge(this, StandaloneRuntime.clientSecret(this));
            int port = bridge.start();
            synchronized (lifecycle) {
                if (stopping) throw new IOException("service is stopping");
                StandaloneRuntime.writePhoneBridgePort(this, port);
                phoneBridge = bridge;
            }
        } catch (IOException | RuntimeException failure) {
            if (bridge != null) bridge.stop();
            StandaloneRuntime.clearPhoneBridgePort(this);
            Log.w(TAG, "Phone control bridge: " + failure.getMessage());
        }
    }

    /** Keeps the CPU awake from the first active AI run until the project reports that all runs finished. */
    private void watchAi() {
        String folder = getString(R.string.project_folder);
        File project = new File(getFilesDir(), folder);
        boolean held = false;
        try {
            while (!stopping && process != null && process.isAlive()) {
                Integer runs = activeRuns(project);
                aiActive = runs != null && runs > 0;
                PhoneOverlay.runs(runs);
                long hidden = backgroundSince;
                if (hidden != 0 && runs != null && runs == 0 && !keepResident(this)
                    && SystemClock.elapsedRealtime() - hidden >= BACKGROUND_STOP_MS) {
                    idleStopped = true;
                    StartupLog.append(this, "Stopped after 30 minutes in the background with no AI running");
                    Log.i(TAG, "Background idle: stopping the local project");
                    stopSelf();
                    break;
                }
                AiWakePolicy.Decision decision = AiWakePolicy.decide(runs);
                if (decision == AiWakePolicy.Decision.HOLD) {
                    aiWake.acquire(AI_HOLD_MS);
                    if (!held) Log.i(TAG, "AI running: keeping the CPU awake");
                    held = true;
                } else if (decision == AiWakePolicy.Decision.RELEASE && held) {
                    if (aiWake.isHeld()) aiWake.release();
                    Log.i(TAG, "AI finished: wake lock released");
                    held = false;
                }
                if (briefWake.isHeld()) briefWake.release();
                synchronized (SIGNAL) { SIGNAL.wait(PhoneOverlay.watching() ? WATCH_INTERVAL_MS : CHECK_INTERVAL_MS); }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } finally {
            if (aiWake.isHeld()) aiWake.release();
            if (briefWake.isHeld()) briefWake.release();
        }
    }

    /** Tells the runtime manager about foreground, background or memory pressure. Best effort. */
    private static void postActivity(StandaloneService service, String state) {
        HttpURLConnection connection = null;
        try {
            File project = new File(service.getFilesDir(), service.getString(R.string.project_folder));
            JSONObject address = new JSONObject(read(new File(project, ".runtime/runtime-address.json"), 16_384));
            int port = address.getJSONObject("ports").getInt("frontPort");
            if (port < 1024 || port > 65535) return;
            String token = read(new File(project, "local-secrets/runtime/service-token"), 1_024).trim();
            if (token.isEmpty()) return;
            connection = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/api/runtime/activity")
                .openConnection(java.net.Proxy.NO_PROXY);
            connection.setConnectTimeout(1_000);
            connection.setReadTimeout(3_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", "application/json");
            try (OutputStream body = connection.getOutputStream()) {
                body.write(("{\"state\":" + JSONObject.quote(state) + "}").getBytes(StandardCharsets.UTF_8));
            }
            connection.getResponseCode();
        } catch (IOException | JSONException | RuntimeException ignored) {
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** Active AI runs reported by the project's agent, or null when the status is unavailable. */
    private static Integer activeRuns(File project) {
        JSONObject status = request(project, "GET", "/api/status");
        return status != null && status.has("activeRuns") ? status.optInt("activeRuns", 0) : null;
    }

    /** JSON answer of the local project, or null when it is unavailable or refuses. */
    private static JSONObject request(File project, String method, String path) {
        HttpURLConnection connection = null;
        try {
            JSONObject address = new JSONObject(read(new File(project, ".runtime/runtime-address.json"), 16_384));
            int port = address.getJSONObject("ports").getInt("frontPort");
            if (port < 1024 || port > 65535) return null;
            String token = read(new File(project, "local-secrets/runtime/service-token"), 1_024).trim();
            if (token.isEmpty()) return null;
            connection = (HttpURLConnection) new URL("http://127.0.0.1:" + port + path)
                .openConnection(java.net.Proxy.NO_PROXY);
            connection.setConnectTimeout(1_000);
            connection.setReadTimeout(3_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            int code = connection.getResponseCode();
            if (code != 200 && code != 202) return null;
            try (InputStream stream = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int size;
                while ((size = stream.read(buffer)) != -1) {
                    if (body.size() + size > 1_048_576) return null;
                    body.write(buffer, 0, size);
                }
                return new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8));
            }
        } catch (IOException | JSONException | RuntimeException failure) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /**
     * Stop in the floating window: phone actions are already refused. Also ends the conversation
     * when only one is running; with several, the one using the phone is not known.
     */
    static void stopAi() {
        StandaloneService service = current;
        if (service == null || service.stopping) return;
        try { service.reporter.execute(service::cancelOnlyRun); }
        catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    private void cancelOnlyRun() {
        File project = new File(getFilesDir(), getString(R.string.project_folder));
        JSONObject answer = request(project, "GET", "/api/sessions");
        org.json.JSONArray sessions = answer == null ? null : answer.optJSONArray("sessions");
        String only = null;
        int count = 0;
        for (int index = 0; sessions != null && index < sessions.length(); index++) {
            JSONObject session = sessions.optJSONObject(index);
            if (session == null || !session.optBoolean("running", false)) continue;
            only = session.optString("id");
            count++;
        }
        if (count == 1 && only.matches("[A-Za-z0-9_-]{1,160}")) {
            boolean accepted = request(project, "POST", "/api/sessions/" + only + "/cancel") != null;
            Log.i(TAG, accepted ? "Stop pressed: AI run cancelled" : "Stop pressed: the AI run did not confirm");
        } else {
            Log.i(TAG, "Stop pressed: phone control refused; running conversations: " + count);
        }
        checkAi();
    }

    /** Asks for the AI status now instead of at the next interval. */
    static void checkAi() {
        synchronized (SIGNAL) { SIGNAL.notifyAll(); }
    }

    private static String read(File file, int limit) throws IOException {
        if (!file.isFile() || file.length() > limit) throw new IOException("Unavailable " + file.getName());
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Override public void onDestroy() {
        synchronized (lifecycle) {
            stopping = true;
            if (process != null && process.isAlive()) {
                Thread end = new Thread(() -> {
                    try { LinuxRuntime.end(); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                }, "end-linux-runtime");
                end.start();
            }
            if (phase != Phase.FAILED) phase = Phase.STOPPED;
        }
        if (current == this) current = null;
        synchronized (SIGNAL) { SIGNAL.notifyAll(); }
        worker.shutdownNow();
        monitor.shutdownNow();
        reporter.shutdownNow();
        aiActive = false;
        PhoneOverlay.reset();
        Console.of(this).closeIfIdle();
        // While the project restarts for new AI settings the link is still wanted.
        if (!restartWanted) AiLink.of(this).close();
        PhoneBridge bridge;
        synchronized (lifecycle) {
            bridge = phoneBridge;
            phoneBridge = null;
            StandaloneRuntime.clearPhoneBridgePort(this);
        }
        if (bridge != null) bridge.stop();
        if (aiWake.isHeld()) aiWake.release();
        if (briefWake.isHeld()) briefWake.release();
        super.onDestroy();
    }
}
