package org.saplingagent.android;

import android.os.Process;
import android.os.SystemClock;
import android.system.OsConstants;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Ends the project's Linux processes. PRoot ignores SIGTERM, so {@code Process.destroy()} leaves the
 * project running; a later start then finds it, exits at once and takes phone control down with it.
 */
final class LinuxRuntime {
    private static final String TAG = "SaplingagentLocal";
    /** Time for the project to save its state and stop its services. */
    private static final long GRACE_MS = 8_000;
    private static final long KILL_MS = 3_000;

    /** Marks the command line's PRoot, which end() leaves alone. */
    static final String CONSOLE = "SAPLING_CONSOLE=1";
    private static final String PROJECT = ":/run/saplingagent-start.sh";

    private LinuxRuntime() { }

    /** Sends a signal to what the command line's shell is running, not to the shell itself. */
    static void signalConsoleCommand(int signal) {
        for (int root : roots(CONSOLE)) for (int shell : children(root)) signalBelow(shell, signal);
    }

    private static void signalBelow(int parent, int signal) {
        for (int child : children(parent)) {
            signalBelow(child, signal);
            Process.sendSignal(child, signal);
        }
    }

    /** Ends the command line with everything it runs. */
    static void endConsole() {
        for (int root : roots(CONSOLE)) for (int shell : children(root)) Process.killProcess(shell);
    }

    /** Blocks until the runtime has ended; returns at once when none is running. Not for the main thread. */
    static synchronized void end() throws InterruptedException {
        List<Integer> roots = roots();
        if (roots.isEmpty()) return;
        for (int root : roots) for (int child : children(root)) Process.sendSignal(child, OsConstants.SIGTERM);
        if (ended(GRACE_MS)) { Log.i(TAG, "Linux runtime stopped"); return; }
        // Without its first process PRoot (--kill-on-exit) ends the others and itself.
        for (int root : roots()) for (int child : children(root)) Process.killProcess(child);
        if (ended(KILL_MS)) { Log.w(TAG, "Linux runtime stopped after the grace period"); return; }
        for (int root : roots()) {
            for (int child : children(root)) Process.killProcess(child);
            Process.killProcess(root);
        }
        Log.w(TAG, ended(KILL_MS) ? "Linux runtime killed" : "Linux runtime did not stop");
    }

    private static boolean ended(long limit) throws InterruptedException {
        long until = SystemClock.elapsedRealtime() + limit;
        while (!roots().isEmpty()) {
            if (SystemClock.elapsedRealtime() >= until) return false;
            Thread.sleep(100);
        }
        return true;
    }

    private static List<Integer> roots() { return roots(PROJECT); }

    /** This app's PRoot processes with that argument. Android shows an app only its own processes. */
    private static List<Integer> roots(String argument) {
        List<Integer> found = new ArrayList<>();
        for (int pid : pids()) {
            String command = read(pid, "cmdline");
            int end = command.indexOf('\0');
            if (end > 0 && command.substring(0, end).endsWith("/libproot.so")
                && command.contains(argument + "\0")) found.add(pid);
        }
        return found;
    }

    private static List<Integer> children(int parent) {
        List<Integer> found = new ArrayList<>();
        for (int pid : pids()) if (read(pid, "status").contains("\nPPid:\t" + parent + "\n")) found.add(pid);
        return found;
    }

    private static List<Integer> pids() {
        List<Integer> found = new ArrayList<>();
        String[] names = new File("/proc").list();
        if (names != null) for (String name : names) if (name.matches("[0-9]{1,9}")) found.add(Integer.parseInt(name));
        return found;
    }

    private static String read(int pid, String file) {
        try { return new String(Files.readAllBytes(new File("/proc/" + pid, file).toPath()), StandardCharsets.UTF_8); }
        catch (IOException | SecurityException gone) { return ""; }
    }
}
