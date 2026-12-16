package org.saplingagent.android;

import com.android.apksig.ApkSigner;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * Builds a derived APK from an installed one: every original entry is copied byte for byte
 * (same compression), the manifest and the named assets are replaced, old signatures are
 * dropped, and the result is signed with APK Signature Scheme v2/v3 (apksig). Plain Java so the
 * host test can derive from a real APK.
 */
final class ApkDeriver {
    private static final int LOCAL = 0x04034b50;
    private static final int CENTRAL = 0x02014b50;
    private static final int END = 0x06054b50;
    private static final long LIMIT = 0xffffffffL;

    /** A new or replacing entry, stored uncompressed; its CRC-32 is already known. */
    static final class Entry {
        final String name;
        final File file;
        final byte[] bytes;
        final long size;
        final long crc;

        Entry(String name, File file, long crc) {
            this.name = name;
            this.file = file;
            this.bytes = null;
            this.size = file.length();
            this.crc = crc;
        }

        Entry(String name, byte[] bytes) {
            this.name = name;
            this.file = null;
            this.bytes = bytes;
            this.size = bytes.length;
            CRC32 checksum = new CRC32();
            checksum.update(bytes);
            this.crc = checksum.getValue();
        }
    }

    private static final class Original {
        String name;
        int flags;
        int method;
        int time;
        int date;
        long crc;
        long compressed;
        long size;
        int madeBy;
        long external;
        long localOffset;
    }

    interface Progress {
        void copied(long bytes);
    }

    private ApkDeriver() {}

    static byte[] readEntry(File apk, String wanted) throws IOException {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(apk)) {
            java.util.zip.ZipEntry entry = zip.getEntry(wanted);
            if (entry == null) throw new IOException(wanted + " is missing from " + apk.getName());
            try (InputStream input = zip.getInputStream(entry)) {
                java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
                copy(input, output, Long.MAX_VALUE, null);
                return output.toByteArray();
            }
        }
    }

    /** Writes the unsigned derived APK: the base entries in order, then the replacements. */
    static void writeUnsigned(File base, File output, List<Entry> replacements, Progress progress) throws IOException {
        Map<String, Entry> pending = new LinkedHashMap<>();
        for (Entry entry : replacements) pending.put(entry.name, entry);
        List<Original> originals = readCentralDirectory(base);
        List<byte[]> central = new ArrayList<>();
        try (RandomAccessFile source = new RandomAccessFile(base, "r");
             CountingStream target = new CountingStream(new BufferedOutputStream(new FileOutputStream(output), 1 << 16))) {
            for (Original original : originals) {
                if (signatureFile(original.name)) continue;
                Entry replacement = pending.remove(original.name);
                if (replacement != null) {
                    central.add(writeNew(target, replacement, progress));
                    continue;
                }
                source.seek(original.localOffset);
                byte[] local = new byte[30];
                source.readFully(local);
                ByteBuffer header = ByteBuffer.wrap(local).order(ByteOrder.LITTLE_ENDIAN);
                if (header.getInt(0) != LOCAL) throw new IOException("Damaged APK entry " + original.name);
                source.seek(original.localOffset + 30 + (header.getShort(26) & 0xffff) + (header.getShort(28) & 0xffff));
                long offset = target.count;
                byte[] name = original.name.getBytes(StandardCharsets.UTF_8);
                int flags = original.flags & ~0x0008;
                target.write(localHeader(name, flags, original.method, original.time, original.date, original.crc, original.compressed, original.size));
                copy(new RandomAccessInput(source), target, original.compressed, progress);
                central.add(centralHeader(name, flags, original.method, original.time, original.date, original.crc,
                    original.compressed, original.size, original.madeBy, original.external, offset));
            }
            for (Entry entry : pending.values()) central.add(writeNew(target, entry, progress));
            long start = target.count;
            for (byte[] record : central) target.write(record);
            long size = target.count - start;
            if (start > LIMIT || central.size() > 0xffff) throw new IOException("The derived app is larger than 4 GB, which this packager does not support.");
            ByteBuffer end = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN);
            end.putInt(END).putShort((short) 0).putShort((short) 0).putShort((short) central.size())
                .putShort((short) central.size()).putInt((int) size).putInt((int) start).putShort((short) 0);
            target.write(end.array());
        }
    }

    /** Signs with v2 and v3 only (minSdk 26 needs no JAR signature). */
    static void sign(File unsigned, File output, PrivateKey key, List<X509Certificate> certificates, int minSdk) throws Exception {
        ApkSigner.SignerConfig signer = new ApkSigner.SignerConfig.Builder("saplingagent", key, certificates).build();
        new ApkSigner.Builder(Collections.singletonList(signer))
            .setInputApk(unsigned).setOutputApk(output).setMinSdkVersion(minSdk)
            .setV1SigningEnabled(false).setV2SigningEnabled(true).setV3SigningEnabled(true).setV4SigningEnabled(false)
            .build().sign();
    }

    private static boolean signatureFile(String name) {
        if (!name.startsWith("META-INF/")) return false;
        String file = name.substring(9);
        if (file.contains("/")) return false;
        String upper = file.toUpperCase(java.util.Locale.ROOT);
        return upper.equals("MANIFEST.MF") || upper.endsWith(".SF") || upper.endsWith(".RSA")
            || upper.endsWith(".DSA") || upper.endsWith(".EC") || upper.startsWith("SIG-");
    }

    private static byte[] writeNew(CountingStream target, Entry entry, Progress progress) throws IOException {
        long offset = target.count;
        byte[] name = entry.name.getBytes(StandardCharsets.UTF_8);
        int flags = 0x0800; // UTF-8 names
        int date = (2008 - 1980) << 9 | 1 << 5 | 1;
        target.write(localHeader(name, flags, 0, 0, date, entry.crc, entry.size, entry.size));
        if (entry.bytes != null) {
            target.write(entry.bytes);
        } else {
            try (InputStream input = new FileInputStream(entry.file)) {
                long copied = copy(input, target, entry.size, progress);
                if (copied != entry.size) throw new IOException(entry.name + " changed while it was being packaged");
            }
        }
        // Made by version 2.0 on MS-DOS: no Unix mode, so unzip tools use their defaults.
        return centralHeader(name, flags, 0, 0, date, entry.crc, entry.size, entry.size, 20, 0, offset);
    }

    private static byte[] localHeader(byte[] name, int flags, int method, int time, int date, long crc, long compressed, long size) throws IOException {
        if (compressed > LIMIT || size > LIMIT) throw new IOException("An APK entry is larger than 4 GB.");
        ByteBuffer header = ByteBuffer.allocate(30 + name.length).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(LOCAL).putShort((short) 20).putShort((short) flags).putShort((short) method)
            .putShort((short) time).putShort((short) date).putInt((int) crc).putInt((int) compressed).putInt((int) size)
            .putShort((short) name.length).putShort((short) 0).put(name);
        return header.array();
    }

    private static byte[] centralHeader(byte[] name, int flags, int method, int time, int date, long crc, long compressed,
                                        long size, int madeBy, long external, long offset) throws IOException {
        if (offset > LIMIT) throw new IOException("The derived app is larger than 4 GB, which this packager does not support.");
        ByteBuffer header = ByteBuffer.allocate(46 + name.length).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(CENTRAL).putShort((short) madeBy).putShort((short) 20).putShort((short) flags)
            .putShort((short) method).putShort((short) time).putShort((short) date).putInt((int) crc)
            .putInt((int) compressed).putInt((int) size).putShort((short) name.length).putShort((short) 0)
            .putShort((short) 0).putShort((short) 0).putShort((short) 0).putInt((int) external).putInt((int) offset).put(name);
        return header.array();
    }

    private static List<Original> readCentralDirectory(File apk) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(apk, "r")) {
            long length = file.length();
            int tail = (int) Math.min(length, 22 + 0xffff);
            byte[] buffer = new byte[tail];
            file.seek(length - tail);
            file.readFully(buffer);
            ByteBuffer end = ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN);
            int at = -1;
            for (int i = tail - 22; i >= 0; i--) {
                if (end.getInt(i) == END) {
                    at = i;
                    break;
                }
            }
            if (at < 0) throw new IOException(apk.getName() + " is not a ZIP archive");
            int count = end.getShort(at + 10) & 0xffff;
            long size = end.getInt(at + 12) & LIMIT;
            long offset = end.getInt(at + 16) & LIMIT;
            byte[] directory = new byte[(int) size];
            file.seek(offset);
            file.readFully(directory);
            ByteBuffer records = ByteBuffer.wrap(directory).order(ByteOrder.LITTLE_ENDIAN);
            List<Original> entries = new ArrayList<>(count);
            int position = 0;
            for (int index = 0; index < count; index++) {
                if (records.getInt(position) != CENTRAL) throw new IOException("Damaged central directory in " + apk.getName());
                Original entry = new Original();
                entry.flags = records.getShort(position + 8) & 0xffff;
                entry.method = records.getShort(position + 10) & 0xffff;
                entry.time = records.getShort(position + 12) & 0xffff;
                entry.date = records.getShort(position + 14) & 0xffff;
                entry.crc = records.getInt(position + 16) & LIMIT;
                entry.compressed = records.getInt(position + 20) & LIMIT;
                entry.size = records.getInt(position + 24) & LIMIT;
                int nameLength = records.getShort(position + 28) & 0xffff;
                int extraLength = records.getShort(position + 30) & 0xffff;
                int commentLength = records.getShort(position + 32) & 0xffff;
                entry.madeBy = records.getShort(position + 4) & 0xffff;
                entry.external = records.getInt(position + 38) & LIMIT;
                entry.localOffset = records.getInt(position + 42) & LIMIT;
                if (entry.compressed == LIMIT || entry.size == LIMIT || entry.localOffset == LIMIT) {
                    throw new IOException("ZIP64 APKs are not supported");
                }
                entry.name = new String(directory, position + 46, nameLength, StandardCharsets.UTF_8);
                entries.add(entry);
                position += 46 + nameLength + extraLength + commentLength;
            }
            return entries;
        }
    }

    static long copy(InputStream input, OutputStream output, long limit, Progress progress) throws IOException {
        byte[] buffer = new byte[1 << 16];
        long total = 0;
        while (total < limit) {
            int read = input.read(buffer, 0, (int) Math.min(buffer.length, limit - total));
            if (read < 0) break;
            output.write(buffer, 0, read);
            total += read;
            if (progress != null) progress.copied(read);
        }
        return total;
    }

    private static final class CountingStream extends OutputStream {
        private final OutputStream target;
        long count;

        CountingStream(OutputStream target) {
            this.target = target;
        }

        @Override public void write(int value) throws IOException {
            target.write(value);
            count++;
        }

        @Override public void write(byte[] data, int offset, int length) throws IOException {
            target.write(data, offset, length);
            count += length;
        }

        @Override public void flush() throws IOException {
            target.flush();
        }

        @Override public void close() throws IOException {
            target.close();
        }
    }

    private static final class RandomAccessInput extends InputStream {
        private final RandomAccessFile file;

        RandomAccessInput(RandomAccessFile file) {
            this.file = file;
        }

        @Override public int read() throws IOException {
            return file.read();
        }

        @Override public int read(byte[] data, int offset, int length) throws IOException {
            return file.read(data, offset, length);
        }
    }
}
