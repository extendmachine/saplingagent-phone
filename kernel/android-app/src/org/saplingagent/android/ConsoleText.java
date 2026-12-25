package org.saplingagent.android;

import java.util.regex.Pattern;

/** The text of the command line: drops colour codes, rewrites progress lines, keeps the newest part. */
final class ConsoleText {
    private static final Pattern CODES = Pattern.compile("\u001b(\\[[0-9;?]*[ -/]*[@-~]|\\][^\u0007\u001b]*(\u0007|\u001b\\\\)|[()][A-Z0-9]|[=>78])");
    private final StringBuilder text = new StringBuilder();
    private final int limit;
    private boolean returned;
    private String unfinished = "";
    private boolean cut;

    ConsoleText(int limit) { this.limit = limit; }

    void append(String added) {
        String input = CODES.matcher(unfinished + added).replaceAll("");
        // A code may be split between two reads.
        int escape = input.lastIndexOf('\u001b');
        unfinished = escape >= 0 && input.length() - escape < 64 ? input.substring(escape) : "";
        if (!unfinished.isEmpty()) input = input.substring(0, escape);
        for (int index = 0; index < input.length(); index++) {
            char value = input.charAt(index);
            if (value == '\r') { returned = true; continue; }
            // A lone carriage return starts the same line again, as progress bars do.
            if (returned && value != '\n') text.setLength(text.lastIndexOf("\n") + 1);
            returned = false;
            if (value >= ' ' || value == '\n' || value == '\t') text.append(value);
        }
        if (text.length() > limit) {
            int from = text.indexOf("\n", text.length() - limit * 3 / 4);
            text.delete(0, from < 0 ? text.length() - limit * 3 / 4 : from + 1);
            cut = true;
        }
    }

    boolean cut() { return cut; }
    void clear() { text.setLength(0); returned = false; unfinished = ""; cut = false; }
    @Override public String toString() { return text.toString(); }
}
