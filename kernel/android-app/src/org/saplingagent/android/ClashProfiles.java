package org.saplingagent.android;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The user's Clash profiles. They hold server passwords, so they stay in {@code files/clash}: outside
 * the project and its Linux system, and never part of a packaged app.
 */
final class ClashProfiles {
    static final class Profile {
        final String id, name, link;
        Profile(String id, String name, String link) { this.id = id; this.name = name; this.link = link; }
    }

    private static final int LIMIT = 16 * 1024 * 1024;
    private static final Pattern PROXIES = Pattern.compile("(?m)^\\s*[\"']?(proxies|proxy-providers)[\"']?\\s*:");
    private final Context context;
    private final File folder;

    ClashProfiles(Context context) {
        this.context = context;
        folder = new File(context.getFilesDir(), "clash");
    }

    /** The core's own files: address lists, downloaded providers and the chosen servers. */
    File home() throws IOException {
        File home = new File(folder, "core");
        if (!home.isDirectory() && !home.mkdirs()) throw new IOException("Could not create " + home.getName());
        return home;
    }

    List<Profile> all() {
        List<Profile> found = new ArrayList<>();
        JSONArray list = index().optJSONArray("profiles");
        for (int at = 0; list != null && at < list.length(); at++) {
            JSONObject item = list.optJSONObject(at);
            if (item != null) found.add(new Profile(item.optString("id"), item.optString("name"), item.optString("link", null)));
        }
        return found;
    }

    /** The profile the VPN uses, or null. */
    Profile selected() {
        String id = index().optString("selected");
        for (Profile profile : all()) if (profile.id.equals(id)) return profile;
        return null;
    }

    String text(Profile profile) throws IOException {
        return new String(Files.readAllBytes(file(profile.id).toPath()), StandardCharsets.UTF_8);
    }

    synchronized void select(String id) throws IOException { save(all(), id); }

    synchronized void delete(String id) throws IOException {
        List<Profile> left = all();
        Profile selected = selected();
        left.removeIf(profile -> profile.id.equals(id));
        save(left, selected == null || selected.id.equals(id) ? left.isEmpty() ? "" : left.get(0).id : selected.id);
        Files.deleteIfExists(file(id).toPath());
    }

    /** Adds a profile and puts it to use. */
    synchronized void add(byte[] data, String name, String link) throws IOException {
        check(data);
        Profile added = new Profile(UUID.randomUUID().toString(), name == null || name.trim().isEmpty() ? "Clash" : name.trim(), link);
        write(file(added.id), data);
        List<Profile> list = all();
        list.add(added);
        save(list, added.id);
    }

    void addLink(String text) throws IOException {
        String link = text.trim();
        if (!link.matches("(?i)https://[^\\s/]+(/\\S*)?")) throw new IOException(context.getString(R.string.vpn_bad_link));
        String[] name = new String[1];
        byte[] data = download(link, name);
        add(data, name[0] == null ? new URL(link).getHost() : name[0], link);
    }

    void update(Profile profile) throws IOException {
        byte[] data = download(profile.link, new String[1]);
        check(data);
        write(file(profile.id), data);
    }

    static byte[] read(InputStream source) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        for (int size; (size = source.read(buffer)) >= 0; ) {
            data.write(buffer, 0, size);
            if (data.size() > LIMIT) throw new IOException("The profile is larger than 16 MB.");
        }
        return data.toByteArray();
    }

    /** The core checks the rest when the VPN starts. */
    static boolean looksRight(byte[] data) {
        try {
            return PROXIES.matcher(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data))).find();
        } catch (CharacterCodingException notText) {
            return false;
        }
    }

    /** The name a service gives its profile, from the Content-Disposition header; null without one. */
    static String fileName(String header) {
        if (header == null) return null;
        Matcher encoded = Pattern.compile("(?i)filename\\*\\s*=\\s*UTF-8''([^;]+)").matcher(header);
        Matcher plain = Pattern.compile("(?i)filename\\s*=\\s*\"?([^\";]+)").matcher(header);
        String name = null;
        try {
            if (encoded.find()) name = URLDecoder.decode(encoded.group(1).trim().replace("+", "%2B"), "UTF-8");
            else if (plain.find()) name = plain.group(1);
        } catch (IOException | IllegalArgumentException broken) {
            return null;
        }
        name = name == null ? "" : name.replaceAll("(?i)\\.ya?ml$", "").trim();
        return name.isEmpty() ? null : name;
    }

    private void check(byte[] data) throws IOException {
        if (!looksRight(data)) throw new IOException(context.getString(R.string.vpn_not_clash));
    }

    /** Services choose the format by the name of the program that asks. */
    private byte[] download(String link, String[] name) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(link).openConnection();
        try {
            connection.setConnectTimeout(15_000);
            connection.setReadTimeout(30_000);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", "clash.meta");
            int code = connection.getResponseCode();
            if (code != 200) throw new IOException(context.getString(R.string.vpn_link_error, code));
            name[0] = fileName(connection.getHeaderField("Content-Disposition"));
            try (InputStream body = connection.getInputStream()) { return read(body); }
        } finally {
            connection.disconnect();
        }
    }

    private JSONObject index() {
        try { return new JSONObject(new String(Files.readAllBytes(new File(folder, "index.json").toPath()), StandardCharsets.UTF_8)); }
        catch (IOException | JSONException none) { return new JSONObject(); }
    }

    private void save(List<Profile> profiles, String selected) throws IOException {
        try {
            JSONArray list = new JSONArray();
            for (Profile profile : profiles) list.put(new JSONObject().put("id", profile.id).put("name", profile.name).putOpt("link", profile.link));
            write(new File(folder, "index.json"), new JSONObject().put("profiles", list).put("selected", selected).toString().getBytes(StandardCharsets.UTF_8));
        } catch (JSONException impossible) {
            throw new IOException(impossible);
        }
    }

    private void write(File target, byte[] data) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not create " + folder.getName());
        File staged = new File(folder, target.getName() + ".tmp");
        Files.write(staged.toPath(), data);
        Files.move(staged.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private File file(String id) { return new File(folder, id + ".yaml"); }
}
