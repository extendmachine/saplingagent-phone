package org.saplingagent.android;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Host test for the on-phone packager: derives an app from a real standalone APK.
 * Usage: ApkDeriverTest BASE_APK WORK_DIR KEYSTORE.p12 PASSWORD
 * kernel/android-app/test/derive-test.sh builds the inputs and checks the output with the SDK tools.
 */
public final class ApkDeriverTest {
    public static void main(String[] args) throws Exception {
        File base = new File(args[0]);
        File work = new File(args[1]);
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (FileInputStream input = new FileInputStream(args[2])) {
            store.load(input, args[3].toCharArray());
        }
        PrivateKey key = (PrivateKey) store.getKey("test", args[3].toCharArray());
        X509Certificate certificate = (X509Certificate) store.getCertificate("test");

        suffixRules();
        String oldPackage = "org.saplingagent.android.standalone";
        String newPackage = oldPackage + ".d01abc123";
        String label = AppPackager.label("Saplingagent（本机）", "01", "修改");
        byte[] original = ApkDeriver.readEntry(base, "AndroidManifest.xml");
        expect(Arrays.equals(AxmlPatcher.patch(original, oldPackage, newPackage, label, 0),
            AxmlPatcher.patch(original, oldPackage, newPackage, label)), "no icon id keeps the icon");
        byte[] manifest = AxmlPatcher.patch(original, oldPackage, newPackage, label, R.mipmap.ic_package_icon);
        String iconEntry = null;
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(base)) {
            for (java.util.Enumeration<? extends java.util.zip.ZipEntry> all = zip.entries(); all.hasMoreElements(); ) {
                String name = all.nextElement().getName();
                if (name.endsWith("/ic_package_image.png")) iconEntry = name;
            }
        }
        expect(iconEntry != null, "replaceable icon image in the base APK");
        java.awt.image.BufferedImage picked = new java.awt.image.BufferedImage(432, 432, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 72; y < 360; y++) for (int x = 72; x < 360; x++) picked.setRGB(x, y, 0xffd02040);
        java.io.ByteArrayOutputStream pickedPng = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(picked, "png", pickedPng);
        Files.write(work.toPath().resolve("icon-entry.txt"), iconEntry.getBytes(StandardCharsets.UTF_8));
        Files.write(work.toPath().resolve("icon.png"), pickedPng.toByteArray());
        List<String> strings = AxmlPatcher.readStrings(ByteBuffer.wrap(manifest).order(ByteOrder.LITTLE_ENDIAN), 8);
        expect(strings.contains(newPackage), "new package in manifest");
        expect(strings.contains(newPackage + ".share"), "renamed share authority");
        expect(!strings.contains(oldPackage), "old package removed");
        expect(strings.contains("org.saplingagent.android.MainActivity"), "class names unchanged");
        expect(strings.contains(label), "literal label");
        expect(ByteBuffer.wrap(manifest).order(ByteOrder.LITTLE_ENDIAN).getInt(4) == manifest.length, "manifest size");

        expect(AppPackager.skipsSystem("seed"), "preset key seed skipped");
        expect(AppPackager.skipsSystem("root/.npm") && !AppPackager.skipsSystem("root/.grok"), "system cache rules");
        expect(AppPackager.skipsProject("local-secrets"), "local-secrets skipped");
        expect(AppPackager.skipsProject(".runtime/kernel-operation.lock"), "runtime lock skipped");
        expect(!AppPackager.skipsProject(".runtime/android-tools/runtimes"), "AI tools kept");
        expect(!AppPackager.skipsProject("data/logs") && AppPackager.skipsProject("logs"), "only top-level logs skipped");

        Path files = work.toPath().resolve("files");
        Path project = files.resolve("Saplingagent");
        Files.createDirectories(project.resolve("local-secrets"));
        Files.write(project.resolve("local-secrets/key.json"), "secret".getBytes(StandardCharsets.UTF_8));
        Files.createDirectories(project.resolve(".runtime"));
        Files.write(project.resolve(".runtime/tool-bindings.json"),
            "{\"tools\":{\"node\":{\"fingerprint\":{\"real\":\"/x\",\"modified\":1765432109876.5}}}}".getBytes(StandardCharsets.UTF_8));
        Files.write(project.resolve(".runtime/kernel-operation.lock"), new byte[0]);
        char[] longName = new char[150];
        Arrays.fill(longName, 'n');
        Path deep = project.resolve("data/" + new String(longName));
        Files.createDirectories(deep);
        Files.write(deep.resolve("chat.json"), "{\"hello\":\"世界\"}".getBytes(StandardCharsets.UTF_8));
        Files.createSymbolicLink(project.resolve("node-link"), files.resolve("debian-v1/usr/bin/node"));
        Files.createSymbolicLink(project.resolve("self-link"), project.resolve("data"));
        Files.createSymbolicLink(project.resolve("relative-link"), project.getFileSystem().getPath("data"));

        Map<String, String> hostToGuest = new LinkedHashMap<>();
        hostToGuest.put(files + "/debian-v1", "");
        hostToGuest.put(files + "/Saplingagent", "/opt/saplingagent/Saplingagent");
        File archive = new File(work, "project.tar.gz");
        long crc;
        try (TarGzWriter tar = new TarGzWriter(archive, hostToGuest)) {
            tar.addTree(project, new TarGzWriter.Filter() {
                @Override public boolean skip(String relative, boolean directory) {
                    return AppPackager.skipsProject(relative);
                }
                @Override public boolean emptyDirectory(String relative) {
                    return false;
                }
                @Override public byte[] replace(String relative) {
                    return relative.equals(".runtime/tool-bindings.json") ? "{\"rounded\":true}\n".getBytes(StandardCharsets.UTF_8) : null;
                }
            });
            tar.close();
            crc = tar.crc();
        }
        java.util.zip.CRC32 check = new java.util.zip.CRC32();
        check.update(Files.readAllBytes(archive.toPath()));
        expect(check.getValue() == crc, "archive CRC");

        File unsigned = new File(work, "unsigned.apk");
        ApkDeriver.writeUnsigned(base, unsigned, Arrays.asList(
            new ApkDeriver.Entry("AndroidManifest.xml", manifest),
            new ApkDeriver.Entry("assets/project.tar.gz", archive, crc),
            new ApkDeriver.Entry("assets/derivation.json", "{\"schemaVersion\":1}\n".getBytes(StandardCharsets.UTF_8)),
            new ApkDeriver.Entry(iconEntry, pickedPng.toByteArray())), null);
        ApkDeriver.sign(unsigned, new File(work, "derived.apk"), key, Collections.singletonList(certificate), 26);
        System.out.println("ApkDeriverTest: derived " + new File(work, "derived.apk") + " label " + label);
        kernelRefresh(new File(work, "kernel-refresh"));
    }

    /** An APK update brings unedited kernel files up to date and keeps local edits and app files. */
    private static void kernelRefresh(File root) throws Exception {
        Path fresh = root.toPath().resolve("apk-project"), installed = root.toPath().resolve("installed");
        write(fresh, "a.txt", "new A");
        write(fresh, "b.txt", "new B");
        write(fresh, "c.txt", "new C");
        write(fresh, "bin/run.sh", "new run");
        write(fresh, "front/app.js", "apk app");
        write(fresh, "kernel/node_modules/dep/index.js", "dependency");
        write(fresh, "kernel/manifest.json", manifest(fresh, "a.txt", "b.txt", "c.txt", "bin/run.sh"));
        write(installed, "a.txt", "old A");
        write(installed, "b.txt", "edited B");
        write(installed, "front/app.js", "user app");
        write(installed, "kernel/manifest.json", "{\"files\": [" + entry("a.txt", sha("old A"), false) + "," + entry("b.txt", sha("old B"), false) + "]}");
        File archive = new File(root, "project.tar.gz");
        try (TarGzWriter tar = new TarGzWriter(archive, Collections.<String, String>emptyMap())) {
            tar.addTree(fresh, new TarGzWriter.Filter() {
                @Override public boolean skip(String relative, boolean directory) { return false; }
                @Override public boolean emptyDirectory(String relative) { return false; }
                @Override public byte[] replace(String relative) { return null; }
            });
        }
        String summary;
        try (java.io.InputStream input = new java.io.FileInputStream(archive)) {
            summary = KernelRefresh.apply(input, new File(root, "stage"), installed.toFile());
        }
        expect(read(installed, "a.txt").equals("new A"), "unedited kernel file updated");
        expect(read(installed, "b.txt").equals("edited B"), "local kernel edit kept: " + summary);
        expect(read(installed, "c.txt").equals("new C"), "new kernel file added");
        expect(installed.resolve("bin/run.sh").toFile().canExecute(), "executable bit");
        expect(read(installed, "front/app.js").equals("user app"), "application file untouched");
        expect(!Files.exists(installed.resolve("kernel/node_modules")), "dependency trees not copied");
        expect(read(installed, "kernel/manifest.json").equals(read(fresh, "kernel/manifest.json")), "manifest replaced");
        expect(!new File(root, "stage").exists(), "stage removed");
        expect(summary.contains("updated: 3") && summary.contains("kept local edits: 1"), summary);
        expect(!KernelRefresh.safe("../x") && !KernelRefresh.safe("/x") && KernelRefresh.safe("kernel/a.mjs"), "path safety");
    }

    private static String manifest(Path root, String... paths) throws Exception {
        StringBuilder files = new StringBuilder();
        for (String path : paths) {
            if (files.length() > 0) files.append(",\n");
            files.append(entry(path, sha(read(root, path)), path.endsWith(".sh")));
        }
        return "{\n  \"schemaVersion\": 3,\n  \"files\": [\n" + files + "\n  ]\n}\n";
    }

    private static String entry(String path, String sha, boolean executable) {
        return "    {\n      \"path\": \"" + path + "\",\n      \"sha256\": \"" + sha + "\",\n      \"bytes\": 1,\n      \"executable\": " + executable + "\n    }";
    }

    private static String sha(String text) throws Exception {
        StringBuilder hex = new StringBuilder();
        for (byte value : java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))) hex.append(String.format("%02x", value));
        return hex.toString();
    }

    private static void write(Path root, String path, String text) throws Exception {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(Path root, String path) throws Exception {
        return new String(Files.readAllBytes(root.resolve(path)), StandardCharsets.UTF_8);
    }

    private static void suffixRules() {
        expect(AppPackager.validSuffix("修改"), "Chinese suffix");
        expect(!AppPackager.validSuffix(""), "empty suffix");
        expect(!AppPackager.validSuffix("a/b"), "slash");
        expect(!AppPackager.validSuffix("0123456789012345678901234"), "too long");
        expect(AppPackager.fileName("Saplingagent（本机）.01-my edit").equals("Saplingagent（本机）.01-my_edit.apk"), "file name");
    }

    private static void expect(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}
