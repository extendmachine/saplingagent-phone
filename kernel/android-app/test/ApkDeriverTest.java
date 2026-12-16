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
        byte[] manifest = AxmlPatcher.patch(ApkDeriver.readEntry(base, "AndroidManifest.xml"), oldPackage, newPackage, label);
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
            new ApkDeriver.Entry("assets/derivation.json", "{\"schemaVersion\":1}\n".getBytes(StandardCharsets.UTF_8))), null);
        ApkDeriver.sign(unsigned, new File(work, "derived.apk"), key, Collections.singletonList(certificate), 26);
        System.out.println("ApkDeriverTest: derived " + new File(work, "derived.apk") + " label " + label);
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
