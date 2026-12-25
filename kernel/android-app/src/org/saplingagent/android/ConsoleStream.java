package org.saplingagent.android;

/**
 * Splits what the command line's shell writes into output and the mark after each command:
 * 0x1E, a token only this shell knows, the exit code, the folder in Base64, 0x1E.
 */
final class ConsoleStream {
    interface Listener {
        void output(String text);
        void finished(int code, String folderBase64);
    }

    static final char MARK = '\u001e';
    private final String start;
    private final Listener listener;
    private final StringBuilder pending = new StringBuilder();

    ConsoleStream(String token, Listener listener) {
        start = MARK + token + " ";
        this.listener = listener;
    }

    /** The lines for the shell: runs the command without giving it the shell's own input. */
    static String script(String token, String commandBase64) {
        return "eval \"$(printf %s '" + commandBase64 + "' | base64 -d)\" </dev/null\n"
            + "printf '\\036%s %s %s\\036' '" + token + "' \"$?\" \"$(pwd | base64 -w0)\"\n";
    }

    void feed(CharSequence text) {
        pending.append(text);
        while (true) {
            int at = pending.indexOf(String.valueOf(MARK));
            if (at < 0) { flush(pending.length()); return; }
            flush(at);
            int compared = Math.min(start.length(), pending.length());
            if (!start.startsWith(pending.substring(0, compared))) { flush(1); continue; }
            int end = pending.indexOf(String.valueOf(MARK), 1);
            if (end < 0) return; // The rest of the mark has not arrived.
            String[] parts = pending.substring(start.length(), end).split(" ", 2);
            pending.delete(0, end + 1);
            listener.finished(Integer.parseInt(parts[0]), parts.length > 1 ? parts[1] : "");
        }
    }

    private void flush(int length) {
        if (length == 0) return;
        String text = pending.substring(0, length);
        pending.delete(0, length);
        listener.output(text);
    }
}
