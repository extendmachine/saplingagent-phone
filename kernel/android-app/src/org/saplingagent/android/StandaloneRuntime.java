package org.saplingagent.android;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class StandaloneRuntime {
    private final Context context;
    private final File files;
    private final File libraries;
    private final String folder;

    StandaloneRuntime(Context context) {
        this.context = context;
        files = context.getFilesDir();
        libraries = new File(context.getApplicationInfo().nativeLibraryDir);
        folder = context.getString(R.string.project_folder);
    }

    ProcessBuilder prepare() throws IOException, InterruptedException {
        File log = StartupLog.runtimeLog(context);
        StartupLog.append(context, "Preparing the local runtime");
        File rootfs = install("debian.tar.gz", "debian-v1", log);
        boolean projectExisted = new File(files, folder).isDirectory();
        File project = install("project.tar.gz", folder, log);
        KernelRefresh.run(context, project, !projectExisted);
        if (!projectExisted) Files.write(engineMarker().toPath(), version().getBytes(StandardCharsets.UTF_8));
        File work = new File(files, ".android-runtime");
        directory(work);
        File startup = new File(work, "start.sh");
        try (InputStream source = context.getAssets().open("start.sh"); OutputStream target = new FileOutputStream(startup)) {
            copy(source, target);
        }
        File secret = clientSecretFile(context);
        clientSecret(context);
        File bridge = phoneBridgeFile(context);
        if (!bridge.exists()) Files.write(bridge.toPath(), new byte[0]);
        addNetworkTools(rootfs, project, log);
        String inside = "/opt/saplingagent/" + folder;
        ProcessBuilder command = linux(rootfs, project,
            "-b", startup.getPath() + ":/run/saplingagent-start.sh",
            "-b", secret.getPath() + ":/run/saplingagent-client-secret",
            "-b", bridge.getPath() + ":/run/saplingagent-phone-bridge", "-w", inside,
            "/usr/bin/env", "-i", "HOME=/root", "LANG=C.UTF-8", "PATH=/usr/local/bin:/usr/bin:/bin",
            "/bin/bash", "/run/saplingagent-start.sh", inside);
        command.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log));
        StartupLog.append(context, "Starting the Linux runtime");
        return command;
    }

    /**
     * The Linux system is unpacked once, so an app update does not bring new programs into it. This adds the
     * network tools from the packages in the APK, without a download. The project also starts without them.
     */
    private void addNetworkTools(File rootfs, File project, File log) throws InterruptedException {
        boolean complete = true;
        for (String tool : Arrays.asList("ping", "nslookup", "dig", "nc", "telnet")) {
            // Some are links into the Linux system, which do not resolve from here.
            complete &= Files.exists(new File(rootfs, "usr/bin/" + tool).toPath(), LinkOption.NOFOLLOW_LINKS);
        }
        if (complete) return;
        StartupLog.append(context, "Adding ping, telnet and other network tools");
        // The first command finishes an installation that was interrupted before.
        String script = "set -e; export DEBIAN_FRONTEND=noninteractive; new=$(mktemp -d); trap 'rm -rf \"$new\"' EXIT\n"
            + "tar -xf - -C \"$new\"; dpkg --configure -a; dpkg --force-confold --refuse-downgrade -iE \"$new\"/*.deb";
        try {
            Process process = linux(rootfs, project, "-w", "/root",
                "/usr/bin/env", "-i", "HOME=/root", "LANG=C.UTF-8", "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                "/bin/bash", "-c", script)
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start();
            try {
                try (InputStream source = context.getAssets().open("network-tools.tar"); OutputStream target = process.getOutputStream()) {
                    copy(source, target);
                }
                if (process.waitFor() != 0) StartupLog.append(context, "The network tools could not be added; the next start tries again");
            } finally {
                // PRoot ignores SIGTERM, so force-stop a child that is still running on error paths.
                if (process.isAlive()) process.destroyForcibly();
            }
        } catch (IOException failure) {
            StartupLog.append(context, "Network tools: " + failure.getMessage());
        }
    }

    private File engineMarker() throws IOException {
        File work = new File(files, ".android-runtime");
        directory(work);
        return new File(work, "account-engine");
    }

    /** Changes with every install or update of the app. */
    private String version() {
        try { return String.valueOf(context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime); }
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { throw new IllegalStateException(impossible); }
    }

    /**
     * Brings the engine of the account's AI into a project unpacked by an older app version. Without it the
     * project would download the engine, which can fail on some networks. Once per app update.
     */
    void addAccountEngine() throws IOException, InterruptedException {
        File marker = engineMarker();
        if (marker.isFile() && version().equals(new String(Files.readAllBytes(marker.toPath()), StandardCharsets.UTF_8))) return;
        StartupLog.append(context, "Adding the AI engine of the account from this app version");
        String inside = "/opt/saplingagent/" + folder, tools = ".runtime/android-tools";
        // Unpacked beside the store and moved in whole, the index last, so an interruption leaves nothing half done.
        String script = "set -e; new=.runtime/account-engine; rm -rf \"$new\"; mkdir -p \"$new\"\n"
            + "tar -xzf - -C \"$new\" --no-same-owner --wildcards './" + tools + "/runtimes/*claude-*' './" + tools + "/index/*claude-*'\n"
            + "for part in runtimes index; do mkdir -p " + tools + "/$part\n"
            + "for item in \"$new\"/" + tools + "/$part/*; do target=" + tools + "/$part/${item##*/}\n"
            + "[ -e \"$target\" ] || mv \"$item\" \"$target\"; done; done; rm -rf \"$new\"";
        Process process = linux(new File(files, "debian-v1"), new File(files, folder), "-w", inside,
            "/usr/bin/env", "-i", "HOME=/root", "LANG=C.UTF-8", "PATH=/usr/local/bin:/usr/bin:/bin", "/bin/bash", "-c", script)
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(StartupLog.runtimeLog(context))).start();
        try {
            try (InputStream source = context.getAssets().open("project.tar.gz"); OutputStream target = process.getOutputStream()) {
                copy(source, target);
            }
            if (process.waitFor() != 0) throw new IOException("The AI engine could not be unpacked.");
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
        Files.write(marker.toPath(), version().getBytes(StandardCharsets.UTF_8));
    }

    /** Runs assign-ai.mjs on the unpacked project, which must be stopped, and returns its answer. */
    org.json.JSONObject assignAi(org.json.JSONObject request) throws IOException, InterruptedException {
        File script = new File(files, ".android-runtime/assign-ai.mjs");
        try (InputStream source = context.getAssets().open("assign-ai.mjs"); OutputStream target = new FileOutputStream(script)) {
            copy(source, target);
        }
        String inside = "/opt/saplingagent/" + folder;
        // The key goes through standard input: arguments and files could be read later.
        Process process = linux(new File(files, "debian-v1"), new File(files, folder),
            "-b", script.getPath() + ":/run/saplingagent-assign-ai.mjs", "-w", inside,
            "/usr/bin/env", "-i", "HOME=/root", "LANG=C.UTF-8", "PATH=/usr/local/bin:/usr/bin:/bin",
            "/usr/local/bin/node", "/run/saplingagent-assign-ai.mjs", inside)
            .redirectError(ProcessBuilder.Redirect.appendTo(StartupLog.runtimeLog(context))).start();
        try {
            try (OutputStream input = process.getOutputStream()) { input.write(request.toString().getBytes(StandardCharsets.UTF_8)); }
            String answer = new String(ClashProfiles.read(process.getInputStream()), StandardCharsets.UTF_8);
            if (process.waitFor() != 0) throw new IOException("The AI of the account could not be saved in the project.");
            return new org.json.JSONObject(answer);
        } catch (org.json.JSONException unexpected) {
            throw new IOException("The AI of the account could not be saved in the project.");
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    /**
     * A shell for the command line, in the same Linux system and project folder but in its own PRoot,
     * so it also works while the project is stopped. Null before the first start has unpacked them.
     */
    ProcessBuilder shell(String directory) throws IOException {
        File rootfs = new File(files, "debian-v1");
        File project = new File(files, folder);
        if (!rootfs.isDirectory() || !project.isDirectory()) return null;
        // stdbuf: programs write each line at once although there is no terminal.
        return linux(rootfs, project, "-w", directory == null ? "/opt/saplingagent/" + folder : directory,
            "/usr/bin/env", "-i", LinuxRuntime.CONSOLE, "HOME=/root", "LANG=C.UTF-8", "TERM=dumb", "PAGER=cat",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "/usr/bin/stdbuf", "-oL", "/bin/bash", "--noprofile", "--norc").redirectErrorStream(true);
    }

    private ProcessBuilder linux(File rootfs, File project, String... rest) throws IOException {
        updateResolver(rootfs);
        String inside = "/opt/saplingagent/" + folder;
        directory(new File(rootfs, inside.substring(1)));
        for (String mount : Arrays.asList("proc", "dev", "run", "tmp")) directory(new File(rootfs, mount));
        File work = new File(files, ".android-runtime");
        directory(work);
        List<String> arguments = new ArrayList<>(Arrays.asList(new File(libraries, "libproot.so").getPath(),
            "--kill-on-exit", "--link2symlink", "-0", "-r", rootfs.getPath(),
            "-b", "/proc", "-b", "/dev", "-b", project.getPath() + ":" + inside));
        arguments.addAll(Arrays.asList(rest));
        ProcessBuilder command = new ProcessBuilder(arguments);
        Map<String, String> env = command.environment();
        env.put("PROOT_TMP_DIR", work.getPath());
        env.put("PROOT_LOADER", new File(libraries, "libproot_loader.so").getPath());
        env.put("LD_LIBRARY_PATH", libraries.getPath());
        return command.directory(files);
    }

    /** App-private secret the WebView presents as a cookie; other apps cannot read it. */
    static synchronized String clientSecret(Context context) throws IOException {
        File file = clientSecretFile(context);
        if (file.isFile()) {
            String existing = new String(Files.readAllBytes(file.toPath()), StandardCharsets.US_ASCII).trim();
            if (existing.matches("[0-9a-f]{64}")) return existing;
        }
        directory(file.getParentFile());
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        StringBuilder hex = new StringBuilder(64);
        for (byte value : random) hex.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        File staged = new File(file.getParentFile(), ".client-secret.tmp");
        Files.write(staged.toPath(), hex.toString().getBytes(StandardCharsets.US_ASCII));
        staged.setReadable(false, false);
        staged.setReadable(true, true);
        staged.setWritable(false, false);
        staged.setWritable(true, true);
        Files.move(staged.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return hex.toString();
    }

    /** The phone-control bridge port, read by the project's MCP tools inside PRoot. */
    static void writePhoneBridgePort(Context context, int port) throws IOException {
        recordPhoneBridge(context, Integer.toString(port));
    }

    /**
     * Empties the port file so the MCP tools never send the client secret to a port this app
     * no longer owns. Called before the bridge starts, when it fails and when the service stops.
     */
    static void clearPhoneBridgePort(Context context) {
        try {
            recordPhoneBridge(context, "");
        } catch (IOException failure) {
            if (!phoneBridgeFile(context).delete() && phoneBridgeFile(context).exists()) {
                android.util.Log.w("SaplingagentLocal", "Could not clear the phone bridge port: " + failure.getMessage());
            }
        }
    }

    private static void recordPhoneBridge(Context context, String value) throws IOException {
        File file = phoneBridgeFile(context);
        directory(file.getParentFile());
        File staged = new File(file.getParentFile(), ".phone-bridge.tmp");
        Files.write(staged.toPath(), value.getBytes(StandardCharsets.UTF_8));
        if (!staged.renameTo(file)) throw new IOException("Could not record the phone bridge port.");
    }

    private static File phoneBridgeFile(Context context) {
        return new File(context.getFilesDir(), ".android-runtime/phone-bridge");
    }

    private static File clientSecretFile(Context context) {
        return new File(context.getFilesDir(), ".android-runtime/client-secret");
    }

    private void updateResolver(File rootfs) throws IOException {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        Network active = manager.getActiveNetwork();
        LinkProperties link = active == null ? null : manager.getLinkProperties(active);
        if (ClashVpnService.isOurs(link)) {
            // The VPN answers DNS for every address, but its own address is gone once it is off.
            link = null;
            for (Network network : manager.getAllNetworks()) {
                NetworkCapabilities kind = manager.getNetworkCapabilities(network);
                if (kind == null || kind.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    || !kind.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
                link = manager.getLinkProperties(network);
                if (link != null && !link.getDnsServers().isEmpty()) break;
            }
        }
        if (link == null || link.getDnsServers().isEmpty()) return;
        StringBuilder contents = new StringBuilder();
        for (InetAddress address : link.getDnsServers()) {
            contents.append("nameserver ").append(address.getHostAddress()).append('\n');
        }
        Files.write(new File(rootfs, "etc/resolv.conf").toPath(), contents.toString().getBytes(StandardCharsets.US_ASCII));
    }

    private File install(String asset, String name, File log) throws IOException, InterruptedException {
        File destination = new File(files, name);
        if (Files.isDirectory(destination.toPath(), LinkOption.NOFOLLOW_LINKS)) return destination;
        StartupLog.append(context, "Extracting " + asset + " (first launch)");
        File stage = new File(files, ".extract-" + name);
        erase(stage.toPath());
        directory(stage);
        Process extractor = new ProcessBuilder("/system/bin/toybox", "tar", "-xozf", "-", "-C", stage.getPath())
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start();
        try {
            try (InputStream source = context.getAssets().open(asset); OutputStream target = extractor.getOutputStream()) {
                copy(source, target);
            }
            int code = extractor.waitFor();
            if (code != 0) throw new IOException("Could not extract " + asset + " (tar exit code " + code + ")");
            if (!stage.renameTo(destination)) throw new IOException("Could not move the extracted " + asset + " into place");
            StartupLog.append(context, "Extracted " + asset);
        } finally {
            if (extractor.isAlive()) extractor.destroy();
        }
        return destination;
    }

    private static void copy(InputStream source, OutputStream target) throws IOException {
        byte[] buffer = new byte[128 * 1024];
        int size;
        while ((size = source.read(buffer)) != -1) target.write(buffer, 0, size);
    }

    private static void directory(File path) throws IOException {
        if (!path.isDirectory() && !path.mkdirs()) throw new IOException("Could not create " + path.getName());
    }

    static void erase(Path path) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(path, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes ignored) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path directory, IOException failure) throws IOException {
                if (failure != null) throw failure;
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
