package org.saplingagent.android;

import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

/**
 * Writes a directory tree as a GNU tar.gz rooted at "./", like the APK build does, so the
 * app's existing toybox extraction installs it unchanged. Records the CRC-32 of the compressed
 * file for a stored APK entry.
 *
 * PRoot stores the targets of symbolic links created inside it as host paths
 * (/data/user/0/<package>/files/debian-v1/usr/bin/...). Those are rewritten back to the
 * in-PRoot paths so the links keep working under another package name.
 */
final class TarGzWriter implements Closeable {
    /** Decides what to leave out, by path relative to the tree root ("a/b"). */
    interface Filter {
        /** Leave the path (and everything below it) out. */
        boolean skip(String relative, boolean directory);
        /** Keep the directory itself but none of its contents. */
        boolean emptyDirectory(String relative);
        /** Replacement contents for a regular file, or null to copy it. */
        byte[] replace(String relative) throws IOException;
    }

    private final CountingOutput file;
    private final CheckedOutputStream checked;
    private final OutputStream gzip;
    private final Map<String, String> hostToGuest;
    private final byte[] buffer = new byte[1 << 16];
    private long entries;

    /** hostToGuest maps host path prefixes (no trailing slash) to in-PRoot prefixes ("" for /). */
    TarGzWriter(File output, Map<String, String> hostToGuest) throws IOException {
        file = new CountingOutput(new BufferedOutputStream(new FileOutputStream(output), 1 << 16));
        checked = new CheckedOutputStream(file, new CRC32());
        gzip = new GZIPOutputStream(checked, 1 << 16) {
            { def.setLevel(Deflater.BEST_SPEED); }
        };
        this.hostToGuest = hostToGuest;
    }

    long crc() {
        return checked.getChecksum().getValue();
    }

    long entries() {
        return entries;
    }

    long compressedBytes() {
        return file.count;
    }

    void addTree(Path root, Filter filter) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
                String relative = relative(root, directory);
                if (!relative.isEmpty() && filter.skip(relative, true)) return FileVisitResult.SKIP_SUBTREE;
                header(relative.isEmpty() ? "./" : "./" + relative + "/", '5', mode(directory, 0755), 0, mtime(attributes), null);
                if (!relative.isEmpty() && filter.emptyDirectory(relative)) return FileVisitResult.SKIP_SUBTREE;
                makeReadable(directory, true);
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attributes) throws IOException {
                String relative = relative(root, path);
                if (filter.skip(relative, false)) return FileVisitResult.CONTINUE;
                if (attributes.isSymbolicLink()) {
                    header("./" + relative, '2', 0777, 0, mtime(attributes), guest(Files.readSymbolicLink(path).toString()));
                } else if (attributes.isRegularFile()) {
                    byte[] replacement = filter.replace(relative);
                    if (replacement != null) {
                        header("./" + relative, '0', mode(path, 0644), replacement.length, mtime(attributes), null);
                        gzip.write(replacement);
                        pad(replacement.length);
                    } else {
                        regular(path, relative, attributes);
                    }
                }
                // Sockets, FIFOs and devices are runtime state; leave them out.
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFileFailed(Path path, IOException failure) throws IOException {
                throw failure;
            }
        });
    }

    private boolean closed;

    /** Ends the archive; safe to call again. */
    @Override public void close() throws IOException {
        if (closed) return;
        closed = true;
        gzip.write(new byte[1024]);
        gzip.close();
    }

    private void regular(Path path, String relative, BasicFileAttributes attributes) throws IOException {
        long size = attributes.size();
        header("./" + relative, '0', mode(path, 0644), size, mtime(attributes), null);
        InputStream input = open(path);
        long written = 0;
        try {
            while (written < size) {
                int read = input.read(buffer, 0, (int) Math.min(buffer.length, size - written));
                if (read < 0) break;
                gzip.write(buffer, 0, read);
                written += read;
            }
        } finally {
            input.close();
        }
        // A file that shrank while it was read keeps its recorded size (zero-filled).
        Arrays.fill(buffer, (byte) 0);
        while (written < size) {
            int fill = (int) Math.min(buffer.length, size - written);
            gzip.write(buffer, 0, fill);
            written += fill;
        }
        pad(size);
    }

    private InputStream open(Path path) throws IOException {
        try {
            return Files.newInputStream(path);
        } catch (AccessDeniedException denied) {
            makeReadable(path, false);
            return Files.newInputStream(path);
        }
    }

    /** Files are owned by this app; give the owner read (and search) access it may have removed. */
    private static void makeReadable(Path path, boolean directory) {
        File file = path.toFile();
        if (!file.canRead()) file.setReadable(true, true);
        if (directory && !file.canExecute()) file.setExecutable(true, true);
    }

    private String guest(String target) {
        for (Map.Entry<String, String> mapping : hostToGuest.entrySet()) {
            String host = mapping.getKey();
            if (target.equals(host)) return mapping.getValue().isEmpty() ? "/" : mapping.getValue();
            if (target.startsWith(host + "/")) return mapping.getValue() + target.substring(host.length());
        }
        return target;
    }

    private void header(String name, char type, int mode, long size, long mtime, String link) throws IOException {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        byte[] linkBytes = link == null ? new byte[0] : link.getBytes(StandardCharsets.UTF_8);
        if (nameBytes.length > 100) longEntry('L', nameBytes);
        if (linkBytes.length > 100) longEntry('K', linkBytes);
        byte[] block = new byte[512];
        System.arraycopy(nameBytes, 0, block, 0, Math.min(100, nameBytes.length));
        octal(block, 100, 8, mode & 07777);
        octal(block, 108, 8, 0);
        octal(block, 116, 8, 0);
        octal(block, 124, 12, size);
        octal(block, 136, 12, Math.max(0, mtime));
        block[156] = (byte) type;
        System.arraycopy(linkBytes, 0, block, 157, Math.min(100, linkBytes.length));
        byte[] magic = "ustar  ".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, block, 257, magic.length);
        byte[] owner = "root".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(owner, 0, block, 265, owner.length);
        System.arraycopy(owner, 0, block, 297, owner.length);
        Arrays.fill(block, 148, 156, (byte) ' ');
        long sum = 0;
        for (byte value : block) sum += value & 0xff;
        octal(block, 148, 7, sum);
        block[155] = ' ';
        gzip.write(block);
        entries++;
    }

    private void longEntry(char type, byte[] value) throws IOException {
        byte[] content = Arrays.copyOf(value, value.length + 1);
        byte[] block = new byte[512];
        byte[] name = "././@LongLink".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(name, 0, block, 0, name.length);
        octal(block, 100, 8, 0644);
        octal(block, 108, 8, 0);
        octal(block, 116, 8, 0);
        octal(block, 124, 12, content.length);
        octal(block, 136, 12, 0);
        block[156] = (byte) type;
        byte[] magic = "ustar  ".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, block, 257, magic.length);
        Arrays.fill(block, 148, 156, (byte) ' ');
        long sum = 0;
        for (byte part : block) sum += part & 0xff;
        octal(block, 148, 7, sum);
        block[155] = ' ';
        gzip.write(block);
        gzip.write(content);
        pad(content.length);
    }

    private void pad(long size) throws IOException {
        int remainder = (int) (size % 512);
        if (remainder != 0) gzip.write(new byte[512 - remainder]);
    }

    private static void octal(byte[] block, int offset, int length, long value) {
        String digits = Long.toOctalString(value);
        if (digits.length() > length - 1) throw new IllegalArgumentException("Value too large for a tar header");
        Arrays.fill(block, offset, offset + length, (byte) '0');
        byte[] bytes = digits.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(bytes, 0, block, offset + length - 1 - bytes.length, bytes.length);
        block[offset + length - 1] = 0;
    }

    private static String relative(Path root, Path path) {
        return root.relativize(path).toString().replace(File.separatorChar, '/');
    }

    /** Whole seconds, the same precision the app's extraction restores. */
    private static long mtime(BasicFileAttributes attributes) {
        return Math.floorDiv(attributes.lastModifiedTime().toMillis(), 1000L);
    }

    private static int mode(Path path, int fallback) {
        try {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS);
            int mode = 0;
            for (PosixFilePermission permission : permissions) {
                switch (permission) {
                    case OWNER_READ: mode |= 0400; break;
                    case OWNER_WRITE: mode |= 0200; break;
                    case OWNER_EXECUTE: mode |= 0100; break;
                    case GROUP_READ: mode |= 040; break;
                    case GROUP_WRITE: mode |= 020; break;
                    case GROUP_EXECUTE: mode |= 010; break;
                    case OTHERS_READ: mode |= 04; break;
                    case OTHERS_WRITE: mode |= 02; break;
                    case OTHERS_EXECUTE: mode |= 01; break;
                    default: break;
                }
            }
            return mode;
        } catch (IOException | UnsupportedOperationException failure) {
            return fallback;
        }
    }

    private static final class CountingOutput extends OutputStream {
        private final OutputStream target;
        long count;

        CountingOutput(OutputStream target) {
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
}
