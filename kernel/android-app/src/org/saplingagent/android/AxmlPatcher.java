package org.saplingagent.android;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Rewrites a compiled (binary XML) AndroidManifest.xml for a derived app: a new package name
 * (and the share provider authority "oldPackage.share") and a
 * literal label in place of each android:label resource reference, and optionally another icon
 * resource for each android:icon. Plain Java so the host test can run it against a real APK.
 */
final class AxmlPatcher {
    /** The share provider authority is the package name plus this suffix. */
    static final String SHARE_SUFFIX = ".share";
    private static final int XML = 0x0003;
    private static final int STRING_POOL = 0x0001;
    private static final int RESOURCE_MAP = 0x0180;
    private static final int START_ELEMENT = 0x0102;
    private static final int LABEL_ATTRIBUTE = 0x01010001;
    private static final int ICON_ATTRIBUTE = 0x01010002;
    private static final int TYPE_REFERENCE = 0x01;
    private static final int TYPE_STRING = 0x03;
    private static final int UTF8_FLAG = 0x100;
    private static final int SORTED_FLAG = 0x1;

    private AxmlPatcher() {}

    static byte[] patch(byte[] manifest, String oldPackage, String newPackage, String label) {
        return patch(manifest, oldPackage, newPackage, label, 0);
    }

    /** As above; a non-zero iconId replaces every android:icon with that resource. */
    static byte[] patch(byte[] manifest, String oldPackage, String newPackage, String label, int iconId) {
        ByteBuffer input = ByteBuffer.wrap(manifest).order(ByteOrder.LITTLE_ENDIAN);
        if (input.getShort(0) != XML || input.getInt(4) != manifest.length) throw new IllegalArgumentException("Not a binary AndroidManifest.xml");
        int poolStart = input.getShort(2) & 0xffff;
        if ((input.getShort(poolStart) & 0xffff) != STRING_POOL) throw new IllegalArgumentException("Manifest string pool is missing");
        int poolSize = input.getInt(poolStart + 4);
        List<String> strings = readStrings(input, poolStart);
        int replaced = 0;
        for (int index = 0; index < strings.size(); index++) {
            String value = strings.get(index);
            if (value.equals(oldPackage)) {
                strings.set(index, newPackage);
                replaced++;
            } else if (value.equals(oldPackage + SHARE_SUFFIX)) {
                strings.set(index, newPackage + SHARE_SUFFIX);
            }
        }
        if (replaced == 0) throw new IllegalArgumentException("The manifest does not name package " + oldPackage);
        int labelIndex = strings.size();
        strings.add(label);

        // Resource IDs of the first strings (attribute names) come from the resource map.
        int[] resourceIds = new int[0];
        for (int offset = poolStart + poolSize; offset < manifest.length; offset += input.getInt(offset + 4)) {
            if ((input.getShort(offset) & 0xffff) == RESOURCE_MAP) {
                int header = input.getShort(offset + 2) & 0xffff;
                resourceIds = new int[(input.getInt(offset + 4) - header) / 4];
                for (int i = 0; i < resourceIds.length; i++) resourceIds[i] = input.getInt(offset + header + 4 * i);
                break;
            }
        }

        byte[] rest = new byte[manifest.length - poolStart - poolSize];
        System.arraycopy(manifest, poolStart + poolSize, rest, 0, rest.length);
        ByteBuffer chunks = ByteBuffer.wrap(rest).order(ByteOrder.LITTLE_ENDIAN);
        int labels = 0;
        int icons = 0;
        for (int offset = 0; offset < rest.length; offset += chunks.getInt(offset + 4)) {
            if ((chunks.getShort(offset) & 0xffff) != START_ELEMENT) continue;
            int header = chunks.getShort(offset + 2) & 0xffff;
            int body = offset + header;
            int attributeStart = chunks.getShort(body + 8) & 0xffff;
            int attributeSize = chunks.getShort(body + 10) & 0xffff;
            int count = chunks.getShort(body + 12) & 0xffff;
            for (int i = 0; i < count; i++) {
                int attribute = body + attributeStart + i * attributeSize;
                int name = chunks.getInt(attribute + 4);
                if (name < 0 || name >= resourceIds.length) continue;
                if (iconId != 0 && resourceIds[name] == ICON_ATTRIBUTE) {
                    chunks.putInt(attribute + 8, -1);
                    chunks.put(attribute + 15, (byte) TYPE_REFERENCE);
                    chunks.putInt(attribute + 16, iconId);
                    icons++;
                    continue;
                }
                if (resourceIds[name] != LABEL_ATTRIBUTE) continue;
                chunks.putInt(attribute + 8, labelIndex);
                chunks.put(attribute + 15, (byte) TYPE_STRING);
                chunks.putInt(attribute + 16, labelIndex);
                labels++;
            }
        }
        if (labels == 0) throw new IllegalArgumentException("The manifest has no android:label to replace");
        if (iconId != 0 && icons == 0) throw new IllegalArgumentException("The manifest has no android:icon to replace");

        int flags = input.getInt(poolStart + 16) & ~(UTF8_FLAG | SORTED_FLAG);
        byte[] pool = writeStrings(strings, flags);
        ByteBuffer output = ByteBuffer.allocate(poolStart + pool.length + rest.length).order(ByteOrder.LITTLE_ENDIAN);
        output.put(manifest, 0, poolStart).put(pool).put(rest);
        output.putInt(4, output.capacity());
        return output.array();
    }

    static List<String> readStrings(ByteBuffer input, int poolStart) {
        int header = input.getShort(poolStart + 2) & 0xffff;
        int count = input.getInt(poolStart + 8);
        int styles = input.getInt(poolStart + 12);
        boolean utf8 = (input.getInt(poolStart + 16) & UTF8_FLAG) != 0;
        int data = poolStart + input.getInt(poolStart + 20);
        if (styles != 0) throw new IllegalArgumentException("Styled manifest strings are not supported");
        List<String> strings = new ArrayList<>(count + 1);
        for (int index = 0; index < count; index++) {
            int at = data + input.getInt(poolStart + header + 4 * index);
            if (utf8) {
                int chars = input.get(at) & 0xff;
                at += (chars & 0x80) != 0 ? 2 : 1;
                int length = input.get(at) & 0xff;
                if ((length & 0x80) != 0) {
                    length = ((length & 0x7f) << 8) | (input.get(at + 1) & 0xff);
                    at += 2;
                } else {
                    at += 1;
                }
                byte[] bytes = new byte[length];
                for (int i = 0; i < length; i++) bytes[i] = input.get(at + i);
                strings.add(new String(bytes, StandardCharsets.UTF_8));
            } else {
                int length = input.getShort(at) & 0xffff;
                at += 2;
                if ((length & 0x8000) != 0) {
                    length = ((length & 0x7fff) << 16) | (input.getShort(at) & 0xffff);
                    at += 2;
                }
                char[] chars = new char[length];
                for (int i = 0; i < length; i++) chars[i] = input.getChar(at + 2 * i);
                strings.add(new String(chars));
            }
        }
        return strings;
    }

    /** A UTF-16 string pool chunk without styles; indexes stay the same as the input list. */
    private static byte[] writeStrings(List<String> strings, int flags) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] offsets = new int[strings.size()];
        for (int index = 0; index < strings.size(); index++) {
            offsets[index] = data.size();
            String value = strings.get(index);
            int length = value.length();
            if (length > 0x7fff) {
                writeShort(data, 0x8000 | (length >>> 16));
                writeShort(data, length & 0xffff);
            } else {
                writeShort(data, length);
            }
            for (int i = 0; i < length; i++) writeShort(data, value.charAt(i));
            writeShort(data, 0);
        }
        while (data.size() % 4 != 0) data.write(0);
        int header = 28;
        int stringsStart = header + 4 * strings.size();
        ByteBuffer chunk = ByteBuffer.allocate(stringsStart + data.size()).order(ByteOrder.LITTLE_ENDIAN);
        chunk.putShort((short) STRING_POOL).putShort((short) header).putInt(chunk.capacity())
            .putInt(strings.size()).putInt(0).putInt(flags).putInt(stringsStart).putInt(0);
        for (int offset : offsets) chunk.putInt(offset);
        chunk.put(data.toByteArray());
        return chunk.array();
    }

    private static void writeShort(ByteArrayOutputStream output, int value) {
        output.write(value & 0xff);
        output.write((value >>> 8) & 0xff);
    }
}
