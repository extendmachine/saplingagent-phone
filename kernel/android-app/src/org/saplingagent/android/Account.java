package org.saplingagent.android;

import android.content.Context;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The user's account: signs in, fetches the AI access and the link to it, and says which AI the project
 * should use. The tokens and keys are kept in {@code files/account}, encrypted with a key of Android's
 * keystore, outside the project. Methods that reach the network block. See ACCOUNT.md.
 */
final class Account {
    /** Why the server refused; {@code reason} is its stable error code or "". */
    static final class Refused extends IOException {
        final int status;
        final String reason;
        Refused(int status, String reason, String message) {
            super(message);
            this.status = status;
            this.reason = reason;
        }
    }

    private static final String TAG = "SaplingagentAccount", KEY = "sapling-account", SKIPPED = "account-skipped";
    static final String DEVICE_LIMIT = "VPN_DEVICE_LIMIT", EXPIRED = "SIGN_IN_AGAIN";
    private static Account shared;

    private final Context context;
    private final String server;
    private final Object tokens = new Object();
    private JSONObject saved;

    private Account(Context context) {
        this.context = context;
        server = context.getString(R.string.account_server) + "/api/v1";
        saved = load();
    }

    static synchronized Account of(Context context) {
        if (shared == null) shared = new Account(context.getApplicationContext());
        return shared;
    }

    // What is known without the network.

    synchronized boolean signedIn() { return saved.has("refresh"); }
    /** Signed in, and an AI was assigned at least once. */
    synchronized boolean ready() { return signedIn() && saved.has("ai"); }
    synchronized String text(String field) { return saved.optString(field); }
    synchronized String model() { return ready() ? saved.optJSONObject("ai").optString("model") : ""; }

    /** Neither signed in nor told to go on without an account: the app shows the sign-in page first. */
    boolean undecided() {
        return !ready() && !context.getSharedPreferences("android-app", Context.MODE_PRIVATE).getBoolean(SKIPPED, false);
    }

    void skip(boolean skip) {
        context.getSharedPreferences("android-app", Context.MODE_PRIVATE).edit().putBoolean(SKIPPED, skip).apply();
    }

    // Signing in and out.

    /** Null when signed in; otherwise the token that {@link #confirm} needs with the 6-digit code. */
    String signIn(String email, String password) throws IOException {
        JSONObject answer = send("POST", "/auth/login", json("email", email, "password", password), null);
        if (answer.optBoolean("requires_2fa")) return answer.optString("temp_token");
        begin(answer, email);
        return null;
    }

    void confirm(String email, String token, String code) throws IOException {
        begin(send("POST", "/auth/login/2fa", json("temp_token", token, "totp_code", code), null), email);
    }

    private void begin(JSONObject answer, String email) throws IOException {
        synchronized (this) {
            // The server ties a link key to one account.
            if (!email.equalsIgnoreCase(saved.optString("email"))) for (String old : new String[] { "private", "public", "ai", "assigned" }) saved.remove(old);
            put("email", email);
        }
        keep(answer);
    }

    /** Fetches everything the AI needs. Safe to repeat: the server returns the same key and address. */
    void fetch() throws IOException {
        JSONObject answer = bootstrap();
        JSONObject vpn = object(answer, "vpn");
        if ("rejected".equals(vpn.optString("status")) && "VPN_PUBLIC_KEY_IN_USE".equals(vpn.optString("reason"))) {
            synchronized (this) { saved.remove("private"); }
            answer = bootstrap();
            vpn = object(answer, "vpn");
        }
        JSONObject api = object(answer, "api");
        boolean needed = api.optBoolean("vpn_required", true);
        if (needed && "rejected".equals(vpn.optString("status"))) throw new Refused(200, vpn.optString("reason"), vpn.optString("reason"));
        JSONArray nodes = vpn.optJSONArray("nodes"), lines = new JSONArray();
        String platform = platform(api);
        try {
            for (int at = 0; nodes != null && at < nodes.length(); at++) {
                JSONObject node = nodes.getJSONObject(at);
                URI inside = URI.create(node.optString("api_base_url", api.getString("base_url")));
                node.put("target", inside.getHost() + ":" + (inside.getPort() < 0 ? 80 : inside.getPort()));
                node.remove("private_key");
                node.remove("config");
                lines.put(node);
            }
            if (needed && lines.length() == 0) throw new Refused(200, "NO_LINE", vpn.optString("status"));
            synchronized (this) {
                saved.put("lines", needed ? lines : new JSONArray()).put("direct", needed ? "" : api.getString("base_url"))
                    .put("key", api.getString("key")).put("platform", platform)
                    .put("balance", object(answer, "account").optDouble("balance", 0));
                store();
            }
        } catch (JSONException | IllegalArgumentException | NullPointerException unexpected) {
            throw unexpected();
        }
    }

    private JSONObject bootstrap() throws IOException {
        JSONObject request;
        synchronized (this) {
            if (!saved.has("device")) put("device", UUID.randomUUID().toString());
        }
        if (text("private").isEmpty()) {
            JSONObject keys = AiLink.of(context).newKeys();
            synchronized (this) {
                put("private", keys.optString("private"));
                put("public", keys.optString("public"));
            }
        }
        synchronized (this) {
            store();
            request = json("device_id", saved.optString("device"), "device_name", (Build.MANUFACTURER + " " + Build.MODEL).trim(),
                "platform", "android", "wg_public_key", saved.optString("public"));
        }
        return authorized("POST", "/client/bootstrap", request);
    }

    /** The kind of AI of the user's group. The server may name it directly later. */
    private String platform(JSONObject api) throws IOException {
        if (!api.optString("platform").isEmpty()) return api.optString("platform");
        if (api.isNull("group_id")) throw new Refused(200, "NO_GROUP", "");
        JSONArray groups = authorized("GET", "/groups/available", null).optJSONArray("list");
        for (int at = 0; groups != null && at < groups.length(); at++) {
            JSONObject group = groups.optJSONObject(at);
            if (group != null && group.optLong("id") == api.optLong("group_id")) return group.optString("platform");
        }
        throw new Refused(200, "NO_GROUP", "");
    }

    /** Opens the link with what is known. Needs no network answer; does nothing without an account. */
    void openLink() throws IOException {
        JSONArray lines;
        String key;
        int port;
        synchronized (this) {
            if (!signedIn() || saved.optJSONArray("lines") == null || saved.optJSONArray("lines").length() == 0) return;
            lines = saved.optJSONArray("lines");
            key = saved.optString("private");
            port = saved.optInt("port");
        }
        int opened = AiLink.of(context).open(lines, key, port);
        synchronized (this) {
            if (opened == port) return;
            try { saved.put("port", opened); } catch (JSONException impossible) { throw new IOException(impossible); }
            store();
        }
    }

    /** The link had to take another local port: the project's AI settings follow it. */
    synchronized void readdress() throws IOException {
        if (!ready() || !text("direct").isEmpty() || saved.optInt("port") == 0) return;
        try { saved.getJSONObject("ai").put("baseUrl", "http://127.0.0.1:" + saved.optInt("port") + "/v1"); }
        catch (JSONException impossible) { throw new IOException(impossible); }
    }

    /** Decides engine and model for the project; the user has nothing to choose. The link should be up. */
    void chooseAi() throws IOException {
        String platform = text("platform"), base;
        boolean claude = "anthropic".equals(platform);
        if (!claude && !"openai".equals(platform) && !"grok".equals(platform)) throw new Refused(200, "PLATFORM", platform);
        synchronized (this) {
            base = saved.optString("direct").replaceAll("/+$", "");
            if (base.isEmpty()) base = "http://127.0.0.1:" + saved.optInt("port");
        }
        String[] models = models(base + "/v1/models", text("key"));
        String model = pick(models, model(), claude);
        if (model == null) throw new Refused(200, "NO_MODEL", platform);
        synchronized (this) {
            try {
                saved.put("ai", new JSONObject().put("label", context.getString(R.string.account_ai)).put("engine", claude ? "claude" : "codex")
                    .put("protocol", claude ? "anthropic" : "responses").put("baseUrl", base + "/v1").put("model", model)
                    .put("contextWindow", 200_000).put("maxOutput", 32_000));
            } catch (JSONException impossible) { throw new IOException(impossible); }
            store();
        }
    }

    /** Keeps the current model while it is offered, otherwise takes the newest general one. */
    static String pick(String[] offered, String current, boolean claude) {
        if (Arrays.asList(offered).contains(current)) return current;
        String best = null;
        for (String model : offered) {
            if (model.matches("(?i).*(image|embed|audio|video|tts|whisper|haiku|mini|nano).*")) continue;
            if (best == null || rank(model) > rank(best)) best = model;
        }
        if (best == null && offered.length > 0) best = offered[0];
        if (best != null) return best;
        return !current.isEmpty() ? current : claude ? "claude-sonnet-5-6" : null;
    }

    /** Version first, so that 5-6 beats 4-6; Sonnet, the general model, wins within Claude. */
    private static long rank(String model) {
        java.util.regex.Matcher version = java.util.regex.Pattern.compile("(?<![0-9])([0-9]{1,2})(?:[.-]([0-9]{1,2}))?(?![0-9])").matcher(model);
        long value = version.find() ? Long.parseLong(version.group(1)) * 100 + (version.group(2) == null ? 0 : Long.parseLong(version.group(2))) : 0;
        return value + (model.contains("sonnet") ? 1_000_000 : 0);
    }

    /** Empty when the list is not available, for example without balance; the default is used then. */
    private static String[] models(String address, String key) {
        HttpURLConnection request = null;
        try {
            request = (HttpURLConnection) new URL(address).openConnection(java.net.Proxy.NO_PROXY);
            request.setConnectTimeout(5_000);
            request.setReadTimeout(15_000);
            request.setInstanceFollowRedirects(false);
            request.setRequestProperty("Authorization", "Bearer " + key);
            request.setRequestProperty("anthropic-version", "2023-06-01");
            request.setRequestProperty("Connection", "close");
            if (request.getResponseCode() != 200) return new String[0];
            try (InputStream body = request.getInputStream()) {
                JSONArray data = new JSONObject(new String(ClashProfiles.read(body), StandardCharsets.UTF_8)).getJSONArray("data");
                String[] names = new String[data.length()];
                for (int at = 0; at < names.length; at++) names[at] = data.getJSONObject(at).getString("id");
                return names;
            }
        } catch (IOException | JSONException | RuntimeException unavailable) {
            return new String[0];
        } finally {
            if (request != null) request.disconnect();
        }
    }

    /** What assign-ai.mjs should change in the project's AI settings before it starts, or null. */
    synchronized JSONObject assignment() {
        try {
            if (!ready()) {
                String remove = saved.optString("remove");
                return remove.isEmpty() ? null : new JSONObject().put("remove", remove);
            }
            JSONObject wanted = wanted();
            // Chosen once: later changes keep the scheme the user may have selected meanwhile.
            return wanted.toString().equals(saved.optString("assigned")) ? null
                : wanted.put("remove", saved.optString("remove")).put("id", saved.optString("profile")).put("activate", saved.optString("assigned").isEmpty());
        } catch (JSONException impossible) {
            return null;
        }
    }

    private JSONObject wanted() throws JSONException {
        return new JSONObject(saved.getJSONObject("ai").toString()).put("apiKey", saved.getString("key"));
    }

    synchronized void assigned(String profile) throws IOException {
        if (ready()) {
            try { put("assigned", wanted().toString()); } catch (JSONException impossible) { throw new IOException(impossible); }
            put("profile", profile);
        }
        saved.remove("remove");
        store();
    }

    /** At every start: brings key, lines and models up to date. Failures leave the last known ones in use. */
    void update() {
        if (!ready()) return;
        try {
            String before = text("lines");
            fetch();
            if (!before.equals(text("lines"))) openLink();
            if (AiLink.of(context).state() == AiLink.State.OFF || AiLink.of(context).await(20_000)) chooseAi();
        } catch (IOException failure) {
            Log.w(TAG, "Account update: " + (failure instanceof Refused ? ((Refused) failure).reason : failure.getClass().getSimpleName()));
        } catch (InterruptedException ended) {
            Thread.currentThread().interrupt();
        }
    }

    /** Ends the session on the server as far as it can be reached, and always on this phone. */
    void signOut() {
        try {
            JSONArray devices = devices();
            for (int at = 0; at < devices.length(); at++) {
                if (isThisDevice(devices.optJSONObject(at))) removeDevice(devices.optJSONObject(at).optLong("id"));
            }
            send("POST", "/auth/logout", json("refresh_token", text("refresh")), text("access"));
        } catch (IOException unreachable) {
            Log.w(TAG, "The server did not confirm the sign-out");
        }
        AiLink.of(context).close();
        synchronized (this) {
            JSONObject rest = new JSONObject();
            // The scheme keeps its id, so that conversations go on after signing in again.
            try { rest.put("device", saved.optString("device")).put("profile", saved.optString("profile")).put("remove", saved.optString("profile")); }
            catch (JSONException impossible) { throw new IllegalStateException(impossible); }
            saved = rest;
            try { store(); }
            catch (IOException failure) { if (!file().delete()) Log.w(TAG, "The saved account could not be removed"); }
        }
        skip(false);
    }

    JSONArray devices() throws IOException {
        JSONArray list = authorized("GET", "/client/devices", null).optJSONArray("list");
        return list == null ? new JSONArray() : list;
    }

    void removeDevice(long id) throws IOException { authorized("DELETE", "/client/devices/" + id, null); }

    boolean isThisDevice(JSONObject device) { return device.optString("device_id").equals(text("device")); }

    // The server.

    private JSONObject authorized(String method, String path, JSONObject body) throws IOException {
        String token = token(null);
        try {
            return send(method, path, body, token);
        } catch (Refused refused) {
            if (refused.status != 401) throw refused;
            return send(method, path, body, token(token));
        }
    }

    /** A valid access token. Renewing invalidates the old refresh token, so only one renewal runs and it is saved first. */
    private String token(String rejected) throws IOException {
        synchronized (tokens) {
            String access = text("access");
            long expires;
            synchronized (this) { expires = saved.optLong("expires"); }
            if (!access.isEmpty() && !access.equals(rejected) && System.currentTimeMillis() < expires - 60_000) return access;
            try {
                keep(send("POST", "/auth/refresh", json("refresh_token", text("refresh")), null));
            } catch (Refused refused) {
                if (refused.status == 401 || refused.status == 403) throw new Refused(refused.status, EXPIRED, refused.reason);
                throw refused;
            }
            return text("access");
        }
    }

    private void keep(JSONObject answer) throws IOException {
        if (answer.optString("access_token").isEmpty() || answer.optString("refresh_token").isEmpty()) throw unexpected();
        synchronized (this) {
            try {
                saved.put("access", answer.getString("access_token")).put("refresh", answer.getString("refresh_token"))
                    .put("expires", System.currentTimeMillis() + answer.optLong("expires_in", 3_600) * 1_000);
            } catch (JSONException impossible) { throw unexpected(); }
            store();
        }
    }

    /** The answer's data; a list arrives as {"list": […]}. */
    private JSONObject send(String method, String path, JSONObject body, String token) throws IOException {
        HttpURLConnection request = (HttpURLConnection) new URL(server + path).openConnection();
        try {
            request.setConnectTimeout(15_000);
            request.setReadTimeout(20_000);
            request.setInstanceFollowRedirects(false);
            request.setUseCaches(false);
            request.setRequestMethod(method);
            request.setRequestProperty("Accept", "application/json");
            request.setRequestProperty("User-Agent", "Saplingagent-Android");
            if (token != null) request.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                request.setDoOutput(true);
                request.setRequestProperty("Content-Type", "application/json");
                try (OutputStream target = request.getOutputStream()) { target.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            }
            int status = request.getResponseCode();
            InputStream source = status < 400 ? request.getInputStream() : request.getErrorStream();
            JSONObject answer;
            try { answer = new JSONObject(source == null ? "" : new String(ClashProfiles.read(source), StandardCharsets.UTF_8)); }
            catch (JSONException notJson) { throw new Refused(status, "", "HTTP " + status); }
            finally { if (source != null) source.close(); }
            if (status != 200 || answer.optInt("code") != 0) {
                throw new Refused(status, answer.optString("reason"), answer.optString("message", "HTTP " + status));
            }
            Object data = answer.opt("data");
            if (data instanceof JSONObject) return (JSONObject) data;
            return data instanceof JSONArray ? json("list", data) : new JSONObject();
        } finally {
            request.disconnect();
        }
    }

    private static JSONObject object(JSONObject from, String name) {
        JSONObject found = from.optJSONObject(name);
        return found == null ? new JSONObject() : found;
    }

    private static JSONObject json(Object... pairs) throws IOException {
        try {
            JSONObject made = new JSONObject();
            for (int at = 0; at < pairs.length; at += 2) made.put((String) pairs[at], pairs[at + 1]);
            return made;
        } catch (JSONException impossible) { throw new IOException(impossible); }
    }

    private static Refused unexpected() { return new Refused(200, "UNEXPECTED", ""); }

    // The encrypted file.

    private File file() { return new File(context.getFilesDir(), "account/state"); }

    private void put(String field, String value) throws IOException {
        try { saved.put(field, value); } catch (JSONException impossible) { throw new IOException(impossible); }
    }

    private JSONObject load() {
        if (!file().isFile()) return new JSONObject();
        try {
            byte[] data = Files.readAllBytes(file().toPath());
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, data, 0, 12));
            return new JSONObject(new String(cipher.doFinal(data, 12, data.length - 12), StandardCharsets.UTF_8));
        } catch (IOException | GeneralSecurityException | JSONException | RuntimeException lost) {
            Log.w(TAG, "The saved account could not be read; sign in again");
            return new JSONObject();
        }
    }

    private synchronized void store() throws IOException {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV(), text = cipher.doFinal(saved.toString().getBytes(StandardCharsets.UTF_8));
            byte[] data = Arrays.copyOf(iv, iv.length + text.length);
            System.arraycopy(text, 0, data, iv.length, text.length);
            Files.createDirectories(file().getParentFile().toPath());
            File staged = new File(file().getParentFile(), "state.tmp");
            Files.write(staged.toPath(), data);
            Files.move(staged.toPath(), file().toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (GeneralSecurityException | RuntimeException failure) {
            throw new IOException(context.getString(R.string.account_not_saved));
        }
    }

    private static SecretKey key() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey found = (SecretKey) store.getKey(KEY, null);
        if (found != null) return found;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
}
