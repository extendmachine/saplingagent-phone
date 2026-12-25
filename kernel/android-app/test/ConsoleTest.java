package org.saplingagent.android;

import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/** Runs a real Bash through ConsoleStream, as Console does in the app. */
public final class ConsoleTest {
    public static void main(String[] args) throws Exception {
        String name = "测试 🇭🇰";
        List<String> found = shell("printf 'no newline'", "echo '" + name + "' && false", "cd /tmp\nX=5", "echo $X; cat; echo end", "if", "printf 'a\\036b'");
        same(found.get(0), "no newline|0");
        same(found.get(1), name + "\n|1");
        same(found.get(2), "|0");
        same(found.get(3), "5\nend\n|0");
        if (!found.get(4).contains("syntax error") || found.get(4).endsWith("|0")) throw new AssertionError(found.get(4));
        same(found.get(5), "a\036b|0");

        // Every way the mark can be split between reads.
        String text = "x\036T 3 L3RtcA==\036y";
        for (int cut = 0; cut <= text.length(); cut++) {
            StringBuilder seen = new StringBuilder();
            ConsoleStream stream = new ConsoleStream("T", listener(seen));
            stream.feed(text.substring(0, cut));
            stream.feed(text.substring(cut));
            same(seen.toString(), "x|3 L3RtcA==;y");
        }

        ConsoleText screen = new ConsoleText(1000);
        screen.append("\u001b[32mgreen\u001b[0m\r\n10%\r20%\r");
        screen.append("done\n\u001b[3");
        screen.append("1mred");
        same(screen.toString(), "green\ndone\nred");
        for (int line = 0; line < 500; line++) screen.append("line " + line + "\n");
        if (screen.toString().length() > 1000 || !screen.cut() || !screen.toString().endsWith("line 499\n")) throw new AssertionError("limit");

        same(ClashProfiles.fileName("attachment; filename=\"My proxy.yaml\""), "My proxy");
        same(ClashProfiles.fileName("attachment; filename=x; filename*=UTF-8''%E6%9C%BA%E5%9C%BA.yml"), "机场");
        same(ClashProfiles.fileName("inline"), null);
        for (String bad : Arrays.asList("<html>", "port: 1")) if (ClashProfiles.looksRight(bad.getBytes(StandardCharsets.UTF_8))) throw new AssertionError(bad);
        if (!ClashProfiles.looksRight("port: 1\nproxies:\n  - {}".getBytes(StandardCharsets.UTF_8))) throw new AssertionError("profile");
        System.out.println("ConsoleTest passed");
    }

    private static ConsoleStream.Listener listener(StringBuilder seen) {
        return new ConsoleStream.Listener() {
            @Override public void output(String text) { seen.append(text); }
            @Override public void finished(int code, String folder) { seen.append('|').append(code).append(' ').append(folder).append(';'); }
        };
    }

    private static List<String> shell(String... commands) throws Exception {
        ProcessBuilder builder = new ProcessBuilder("bash", "--noprofile", "--norc").redirectErrorStream(true);
        builder.environment().put("LC_ALL", "en_US.UTF-8");
        Process shell = builder.start();
        List<String> found = new ArrayList<>();
        StringBuilder output = new StringBuilder();
        ConsoleStream stream = new ConsoleStream("token", new ConsoleStream.Listener() {
            @Override public void output(String text) { output.append(text); }
            @Override public void finished(int code, String folder) { found.add(output + "|" + code); output.setLength(0); }
        });
        OutputStream input = shell.getOutputStream();
        for (String command : commands) {
            input.write(ConsoleStream.script("token", Base64.getEncoder().encodeToString(command.getBytes(StandardCharsets.UTF_8))).getBytes(StandardCharsets.US_ASCII));
        }
        input.close();
        char[] buffer = new char[7];
        try (Reader reader = new InputStreamReader(shell.getInputStream(), StandardCharsets.UTF_8)) {
            for (int size; (size = reader.read(buffer)) >= 0; ) stream.feed(new String(buffer, 0, size));
        }
        return found;
    }

    private static void same(Object found, Object wanted) {
        if (!java.util.Objects.equals(found, wanted)) throw new AssertionError("Expected <" + wanted + "> but found <" + found + ">");
    }
}
