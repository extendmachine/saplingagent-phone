package org.saplingagent.android;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.StatFs;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.Writer;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * Standalone startup log: the Linux runtime output plus app-side steps and
 * failures, shown on the start page when starting fails so a user can copy it.
 * It holds process output only; credentials are never written here.
 */
final class StartupLog {
    private static final int RUNTIME_TAIL = 48 * 1024;
    private static final int PROJECT_TAIL = 12 * 1024;
    static volatile String lastFailure;

    private StartupLog() { }

    static File runtimeLog(Context context) throws IOException {
        File directory = new File(context.getFilesDir(), "logs/android-runtime");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Could not create the log folder");
        return new File(directory, new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()) + ".log");
    }

    static synchronized void append(Context context, String message) {
        try (Writer out = new OutputStreamWriter(new FileOutputStream(runtimeLog(context), true), StandardCharsets.UTF_8)) {
            out.write("[" + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date()) + "] [app] " + message + "\n");
        } catch (IOException ignored) {
            // Logging must never stop the runtime.
        }
    }

    static String describe(Throwable failure) {
        String text = failure.getClass().getSimpleName() + ": " + failure.getMessage();
        Throwable cause = failure.getCause();
        return cause == null ? text : text + " (cause: " + cause.getClass().getSimpleName() + ": " + cause.getMessage() + ")";
    }

    /** Builds the report shown on the start page; reads at most a few tens of KB. */
    static String collect(Context context) {
        StringBuilder report = new StringBuilder();
        String version = "?";
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            version = info.versionName + " (" + info.getLongVersionCode() + ")";
        } catch (Exception ignored) { }
        File files = context.getFilesDir();
        StatFs storage = new StatFs(files.getPath());
        report.append("App: ").append(context.getPackageName()).append(' ').append(version).append('\n')
            .append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            .append(", Android ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")")
            .append(", ABI ").append(Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "?").append('\n')
            .append("Free storage: ").append(storage.getAvailableBytes() / (1024 * 1024)).append(" MB\n")
            .append("Runtime phase: ").append(StandaloneService.phase).append('\n');
        String failure = lastFailure;
        if (failure != null) report.append("Last failure: ").append(failure).append('\n');
        String folder = context.getString(R.string.project_folder);
        section(report, "Android runtime log", latest(new File(files, "logs/android-runtime")), RUNTIME_TAIL);
        section(report, "Project launcher log", latest(new File(files, folder + "/logs/project-launcher")), PROJECT_TAIL);
        section(report, "Runtime manager log", latest(new File(files, folder + "/logs/runtime-manager")), PROJECT_TAIL);
        return report.toString();
    }

    private static File latest(File directory) {
        File[] logs = directory.listFiles((dir, name) -> name.endsWith(".log"));
        if (logs == null || logs.length == 0) return null;
        Arrays.sort(logs, (a, b) -> a.getName().compareTo(b.getName()));
        return logs[logs.length - 1];
    }

    private static void section(StringBuilder report, String title, File file, int limit) {
        report.append("\n===== ").append(title);
        if (file == null) { report.append(": none =====\n"); return; }
        report.append(" (").append(file.getName()).append(") =====\n");
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            long start = Math.max(0, length - limit);
            byte[] bytes = new byte[(int) (length - start)];
            in.seek(start);
            in.readFully(bytes);
            if (start > 0) report.append("…(earlier lines omitted)\n");
            report.append(new String(bytes, StandardCharsets.UTF_8)).append('\n');
        } catch (IOException failure) {
            report.append("Could not read: ").append(failure.getMessage()).append('\n');
        }
    }
}
