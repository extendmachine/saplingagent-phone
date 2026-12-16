package org.saplingagent.android;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * The project is extracted once, so an APK update does not reach it. After an update,
 * this brings the kernel-owned files (kernel/manifest.json) of the extracted project up
 * to the APK's version. A file is replaced only when it still matches the old manifest
 * (or is missing), so local edits are kept. Application files are never touched.
 */
final class KernelRefresh {
    private static final String MARKER = ".kernel-refresh";
    private static final String MANIFEST = "kernel/manifest.json";
    private static final long LARGEST_STAGED = 8L * 1024 * 1024;
    /** One entry of kernel/manifest.json as build-manifest.mjs writes it. */
    private static final Pattern ENTRY = Pattern.compile(
        "\\{\\s*\"path\":\\s*\"([^\"\\\\]+)\",\\s*\"sha256\":\\s*\"([0-9a-f]{64})\",\\s*\"bytes\":\\s*\\d+,\\s*\"executable\":\\s*(true|false)\\s*\\}");

    private KernelRefresh() { }

    /** Call after the project exists. {@code extractedNow} is true for a first extraction. */
    static void run(Context context, File project, boolean extractedNow) {
        File marker = new File(context.getFilesDir(), MARKER);
        String stamp;
        try {
            stamp = String.valueOf(context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime);
        } catch (PackageManager.NameNotFoundException impossible) {
            return;
        }
        try {
            if (!extractedNow && !stamp.equals(read(marker))) {
                StartupLog.append(context, "Updating the project kernel from this app version");
                String summary = refresh(context, project);
                StartupLog.append(context, summary);
            }
        } catch (IOException failure) {
            StartupLog.append(context, "Kernel update skipped: " + failure.getMessage());
        }
        try {
            Files.write(marker.toPath(), stamp.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // The next start tries again.
        }
    }

    private static String refresh(Context context, File project) throws IOException {
        try (InputStream archive = context.getAssets().open("project.tar.gz")) {
            return apply(archive, new File(context.getFilesDir(), ".kernel-stage"), project);
        }
    }

    /** Updates {@code project}'s kernel files from a project .tar.gz; package-visible for the host test. */
    static String apply(InputStream archive, File stage, File project) throws IOException {
        StandaloneRuntime.erase(stage.toPath());
        try {
            try (InputStream source = new GZIPInputStream(new BufferedInputStream(archive, 1 << 16), 1 << 16)) {
                stageSources(source, stage);
            }
            File incoming = new File(stage, MANIFEST);
            if (!incoming.isFile()) return "Kernel update skipped: the app has no kernel manifest";
            Map<String, String> previous = new LinkedHashMap<>();
            for (String[] entry : entries(new File(project, MANIFEST))) previous.put(entry[0], entry[1]);
            List<String[]> files = entries(incoming);
            if (files.isEmpty()) return "Kernel update skipped: the app's kernel manifest lists no files";
            int updated = 0, kept = 0, same = 0;
            StringBuilder keptNames = new StringBuilder();
            for (String[] file : files) {
                String path = file[0], hash = file[1];
                if (!safe(path)) continue;
                File staged = new File(stage, path), current = new File(project, path);
                if (!staged.isFile() || !hash.equals(sha256(staged))) continue;
                String now = current.isFile() ? sha256(current) : null;
                if (hash.equals(now)) { same++; continue; }
                if (now != null && !now.equals(previous.get(path))) {
                    kept++;
                    if (keptNames.length() < 600) keptNames.append(keptNames.length() == 0 ? "" : ", ").append(path);
                    continue;
                }
                place(staged, current, "true".equals(file[2]));
                updated++;
            }
            place(incoming, new File(project, MANIFEST), false);
            return "Kernel files updated: " + updated + ", unchanged: " + same
                + (kept > 0 ? ", kept local edits: " + kept + " (" + keptNames + ")" : "");
        } finally {
            StandaloneRuntime.erase(stage.toPath());
        }
    }

    /** Copies the archive's small source files (no dependency trees or runtime state) into the stage. */
    private static void stageSources(InputStream tar, File stage) throws IOException {
        byte[] header = new byte[512];
        String longName = null;
        while (readFully(tar, header)) {
            if (header[0] == 0) break;
            String name = longName != null ? longName : text(header, 0, 100);
            longName = null;
            long size = Long.parseLong(text(header, 124, 12).trim().isEmpty() ? "0" : text(header, 124, 12).trim(), 8);
            char type = (char) header[156];
            long padded = (size + 511) / 512 * 512;
            if (type == 'L') {
                byte[] value = new byte[(int) size];
                if (!readFully(tar, value)) throw new IOException("Damaged project archive");
                skip(tar, padded - size);
                longName = text(value, 0, value.length);
                continue;
            }
            String relative = name.startsWith("./") ? name.substring(2) : name;
            boolean wanted = (type == '0' || type == 0) && size <= LARGEST_STAGED && safe(relative)
                && !relative.contains("node_modules/") && !relative.startsWith(".runtime/")
                && !relative.startsWith("data/") && !relative.startsWith(".git/");
            if (!wanted) { skip(tar, padded); continue; }
            File target = new File(stage, relative);
            File parent = target.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("Could not stage " + relative);
            try (OutputStream out = new FileOutputStream(target)) { copy(tar, out, size); }
            skip(tar, padded - size);
        }
    }

    private static void place(File source, File target, boolean executable) throws IOException {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("Could not create " + parent.getName());
        File temporary = new File(parent, "." + target.getName() + ".kernel-update");
        Files.copy(source.toPath(), temporary.toPath(), StandardCopyOption.REPLACE_EXISTING);
        if (executable && !temporary.setExecutable(true, false)) throw new IOException("Could not mark " + target.getName() + " executable");
        Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** {path, sha256, executable} for each manifest entry; empty when unreadable. */
    private static List<String[]> entries(File manifest) {
        List<String[]> result = new ArrayList<>();
        try {
            Matcher match = ENTRY.matcher(new String(Files.readAllBytes(manifest.toPath()), StandardCharsets.UTF_8));
            while (match.find()) result.add(new String[] {match.group(1), match.group(2), match.group(3)});
        } catch (IOException unreadable) {
            // Without the old manifest, every differing file counts as a local edit and is kept.
        }
        return result;
    }

    static boolean safe(String path) {
        if (path.isEmpty() || path.startsWith("/") || path.contains("\\") || path.contains("\0")) return false;
        for (String part : path.split("/", -1)) if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        return true;
    }

    private static String sha256(File file) throws IOException {
        try (InputStream input = Files.newInputStream(file.toPath())) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            int size;
            while ((size = input.read(buffer)) != -1) digest.update(buffer, 0, size);
            StringBuilder hex = new StringBuilder();
            for (byte value : digest.digest()) hex.append(String.format("%02x", value));
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IOException(impossible);
        }
    }

    private static String read(File file) {
        try { return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim(); }
        catch (IOException missing) { return ""; }
    }

    private static String text(byte[] bytes, int offset, int length) {
        int end = offset;
        while (end < offset + length && bytes[end] != 0) end++;
        return new String(bytes, offset, end - offset, StandardCharsets.UTF_8);
    }

    private static boolean readFully(InputStream input, byte[] buffer) throws IOException {
        int done = 0;
        while (done < buffer.length) {
            int size = input.read(buffer, done, buffer.length - done);
            if (size < 0) { if (done == 0) return false; throw new IOException("Damaged project archive"); }
            done += size;
        }
        return true;
    }

    private static void copy(InputStream input, OutputStream output, long size) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        while (size > 0) {
            int read = input.read(buffer, 0, (int) Math.min(buffer.length, size));
            if (read < 0) throw new IOException("Damaged project archive");
            output.write(buffer, 0, read);
            size -= read;
        }
    }

    private static void skip(InputStream input, long size) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        while (size > 0) {
            int read = input.read(buffer, 0, (int) Math.min(buffer.length, size));
            if (read < 0) throw new IOException("Damaged project archive");
            size -= read;
        }
    }
}
