package org.saplingagent.android;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.system.OsConstants;
import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/**
 * The app's command line: one shell in the project's Linux system, shared by the user
 * ({@link ConsoleActivity}) and the AI ({@code console_*} tools), so each sees what the other ran.
 * One command runs at a time.
 */
final class Console {
    static final class BusyException extends Exception { }

    /** Text kept on screen, and for one answer to the AI. */
    private static final int SCREEN = 200_000;
    private static final int ANSWER = 24_000;
    private static final long IDLE_MS = 10 * 60_000L;
    private static Console shared;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ConsoleText screen = new ConsoleText(SCREEN);
    private final Runnable close = this::closeIfIdle;
    private ConsoleText last = new ConsoleText(ANSWER);
    private Process shell;
    private OutputStream input;
    private String token;
    private String folder;
    private String command;
    private Integer code;
    private boolean busy;
    private long started;
    private Runnable observer;

    private Console(Context context) { this.context = context.getApplicationContext(); }

    static synchronized Console of(Context context) {
        if (shared == null) shared = new Console(context);
        return shared;
    }

    /** Told on the main thread about every change; null when the page is gone. */
    synchronized void observe(Runnable changed) { observer = changed; }

    synchronized boolean busy() { return busy; }
    synchronized String text() { return screen.toString(); }
    synchronized void clear() { screen.clear(); changed(); }

    /** Starts a command. {@code who} is shown before it when it was not the user. */
    synchronized void run(String typed, String who) throws IOException, BusyException {
        if (busy) throw new BusyException();
        if (shell == null || !shell.isAlive()) open();
        main.removeCallbacks(close);
        busy = true;
        command = typed;
        code = null;
        started = SystemClock.elapsedRealtime();
        last = new ConsoleText(ANSWER);
        String shown = screen.toString();
        screen.append((shown.isEmpty() || shown.endsWith("\n") ? "" : "\n") + (who == null ? "" : who + " ") + "$ " + typed.trim() + "\n");
        changed();
        try {
            input.write(ConsoleStream.script(token, encode(typed)).getBytes(StandardCharsets.US_ASCII));
            input.flush();
        } catch (IOException failure) {
            busy = false;
            throw failure;
        }
    }

    /** Waits until the command has ended, at most that long, and describes it. */
    synchronized JSONObject result(long wait) throws JSONException, InterruptedException {
        long until = SystemClock.elapsedRealtime() + wait;
        for (long left = wait; busy && left > 0; left = until - SystemClock.elapsedRealtime()) wait(left);
        JSONObject answer = new JSONObject().put("running", busy).put("output", last.toString());
        if (command == null) return answer;
        answer.put("command", command);
        if (code != null) answer.put("exitCode", code);
        if (busy) answer.put("seconds", (SystemClock.elapsedRealtime() - started) / 1000);
        if (last.cut()) answer.put("cut", "Only the newest part of the output is shown.");
        if (folder != null) answer.put("folder", folder);
        return answer;
    }

    /** Ctrl+C for the running command; what ignores it is ended a little later. Blocks for up to 4 seconds. */
    void stop() throws InterruptedException {
        for (int signal : new int[] { OsConstants.SIGINT, OsConstants.SIGKILL }) {
            if (!busy()) return;
            LinuxRuntime.signalConsoleCommand(signal);
            synchronized (this) {
                long until = SystemClock.elapsedRealtime() + 2_000;
                for (long left = 2_000; busy && left > 0; left = until - SystemClock.elapsedRealtime()) wait(left);
            }
        }
        // A loop of the shell itself: end the shell; the next command opens a new one in the same folder.
        if (busy()) LinuxRuntime.endConsole();
    }

    /** Ends the shell when nothing runs in it. */
    synchronized void closeIfIdle() {
        if (busy || shell == null || !shell.isAlive()) return;
        try { input.close(); } catch (IOException ignored) { }
    }

    private void open() throws IOException {
        ProcessBuilder builder = new StandaloneRuntime(context).shell(folder);
        if (builder == null) throw new IOException(context.getString(R.string.console_not_ready));
        byte[] random = new byte[12];
        new SecureRandom().nextBytes(random);
        token = Base64.encodeToString(random, Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING);
        Process opened = builder.start();
        shell = opened;
        input = opened.getOutputStream();
        ConsoleStream stream = new ConsoleStream(token, new ConsoleStream.Listener() {
            @Override public void output(String text) { received(opened, text); }
            @Override public void finished(int result, String path) { ended(opened, result, path); }
        });
        Thread reader = new Thread(() -> {
            char[] buffer = new char[8192];
            try (Reader text = new InputStreamReader(opened.getInputStream(), StandardCharsets.UTF_8)) {
                for (int size; (size = text.read(buffer)) >= 0; ) stream.feed(new String(buffer, 0, size));
            } catch (IOException ignored) {
                // The shell ended.
            }
            int result = -1;
            try { result = opened.waitFor(); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            ended(opened, result, null);
        }, "console");
        reader.setDaemon(true);
        reader.start();
    }

    private synchronized void received(Process from, String text) {
        if (from != shell) return;
        screen.append(text);
        last.append(text);
        changed();
    }

    /** {@code path} is null when the shell itself ended, for example after "exit". */
    private synchronized void ended(Process from, int result, String path) {
        if (from != shell) return;
        if (path == null) shell = null;
        else folder = new String(Base64.decode(path, Base64.DEFAULT), StandardCharsets.UTF_8).replaceAll("\n$", "");
        if (busy) {
            busy = false;
            code = result;
            String shown = screen.toString();
            if (result != 0) screen.append((shown.endsWith("\n") ? "" : "\n") + "[" + result + "]\n");
            notifyAll();
            main.removeCallbacks(close);
            main.postDelayed(close, IDLE_MS);
        }
        changed();
    }

    private void changed() { if (observer != null) main.post(observer); }

    private static String encode(String text) {
        return Base64.encodeToString(text.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }
}
