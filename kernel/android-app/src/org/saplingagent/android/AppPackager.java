package org.saplingagent.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StatFs;
import android.provider.MediaStore;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.security.auth.x500.X500Principal;

/**
 * Packages the project as a new app on the phone, from this installed APK: the live Linux
 * system (with every engine the project uses) and the live project, without local-secrets.
 * The derived app is named "<this app's name>.<NN>-<suffix>", gets its own package name and
 * is signed with a key kept in this phone's Android Keystore. The user may pick an image as
 * its icon; otherwise it keeps this app's icon.
 */
final class AppPackager {
    private static final String KEY_ALIAS = "saplingagent-derived-apps";
    private static final String PREFERENCES = "derived-apps";
    private static final String NEXT_NUMBER = "next-number";
    private static final String ROOTFS = "debian-v1";
    private static final int MIN_SDK = 26;
    /** Request code of the image picker; MainActivity forwards the result to {@link #iconPicked}. */
    static final int PICK_ICON = 2;
    /** Adaptive icon layers are 108 dp; the inner 72 dp shows, so the image fills 288 of 432 pixels. */
    private static final int ICON_SIZE = 432;
    private static final int ICON_VISIBLE = 288;

    private static final Object LOCK = new Object();
    private static AppPackager running;
    private static String finishedMessage;
    private static File finishedFile;
    /** The icon picked in the open packaging dialog (null: keep this app's icon). */
    private static IconChoice iconChoice;

    private static final class IconChoice {
        final ImageView preview;
        final Drawable current;
        final Button reset;
        volatile byte[] png;

        IconChoice(ImageView preview, Drawable current, Button reset) {
            this.preview = preview;
            this.current = current;
            this.reset = reset;
        }
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Activity activity;
    private AlertDialog progressDialog;
    private TextView progressText;
    private volatile String progress = "";

    private AppPackager(Activity activity) {
        this.context = activity.getApplicationContext();
        this.activity = activity;
    }

    /** Entry point from the start screen or the runtime page. */
    static void begin(Activity activity) {
        synchronized (LOCK) {
            if (running != null) {
                running.attach(activity);
                return;
            }
        }
        File files = activity.getFilesDir();
        String folder = activity.getString(R.string.project_folder);
        if (!new File(files, ROOTFS).isDirectory() || !new File(files, folder).isDirectory()) {
            new AlertDialog.Builder(activity).setMessage(R.string.package_need_runtime).setPositiveButton(R.string.package_close, null).show();
            return;
        }
        String baseLabel = activity.getApplicationInfo().loadLabel(activity.getPackageManager()).toString();
        int number = preferences(activity).getInt(NEXT_NUMBER, 1);
        String numberText = String.format(Locale.ROOT, "%02d", number);

        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(padding, padding / 2, padding, 0);
        TextView explanation = new TextView(activity);
        explanation.setText(R.string.package_message);
        explanation.setTextSize(14);
        form.addView(explanation);
        EditText suffix = new EditText(activity);
        suffix.setHint(R.string.package_suffix_hint);
        suffix.setSingleLine(true);
        suffix.setFilters(new InputFilter[] { new InputFilter.LengthFilter(24) });
        form.addView(suffix);
        TextView preview = new TextView(activity);
        preview.setTextSize(13);
        form.addView(preview);
        form.addView(iconRow(activity));
        String packagePreview = activity.getPackageName() + ".d" + numberText + "…";
        Runnable refresh = () -> preview.setText(activity.getString(R.string.package_preview,
            label(baseLabel, numberText, suffix.getText().toString().trim()), packagePreview));
        refresh.run();
        suffix.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                refresh.run();
            }
        });
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(R.string.package_title).setView(form)
            .setPositiveButton(R.string.package_start, null).setNegativeButton(R.string.package_cancel, null).create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = suffix.getText().toString().trim();
            if (!validSuffix(value)) {
                suffix.setError(activity.getString(R.string.package_invalid_suffix));
                return;
            }
            byte[] icon = iconChoice == null ? null : iconChoice.png;
            dialog.dismiss();
            AppPackager packager = new AppPackager(activity);
            synchronized (LOCK) {
                if (running != null) return;
                running = packager;
                finishedMessage = null;
                finishedFile = null;
            }
            packager.start(baseLabel, number, value, icon);
        }));
        dialog.setOnDismissListener(closed -> iconChoice = null);
        dialog.show();
    }

    /** Icon preview with "Choose image" and "Use current icon". */
    private static LinearLayout iconRow(Activity activity) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Math.round(12 * density), 0, 0);
        Drawable current = activity.getApplicationInfo().loadIcon(activity.getPackageManager());
        ImageView preview = new ImageView(activity);
        preview.setImageDrawable(current);
        int size = Math.round(56 * density);
        row.addView(preview, new LinearLayout.LayoutParams(size, size));
        LinearLayout side = new LinearLayout(activity);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(Math.round(12 * density), 0, 0, 0);
        TextView hint = new TextView(activity);
        hint.setText(R.string.package_icon_hint);
        hint.setTextSize(13);
        side.addView(hint);
        LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button choose = new Button(activity);
        choose.setText(R.string.package_icon_choose);
        Button reset = new Button(activity);
        reset.setText(R.string.package_icon_reset);
        reset.setVisibility(android.view.View.GONE);
        buttons.addView(choose);
        buttons.addView(reset);
        side.addView(buttons);
        row.addView(side, new LinearLayout.LayoutParams(0, -2, 1f));
        IconChoice choice = new IconChoice(preview, current, reset);
        iconChoice = choice;
        choose.setOnClickListener(view -> {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
            try {
                activity.startActivityForResult(Intent.createChooser(pick, activity.getString(R.string.package_icon_choose)), PICK_ICON);
            } catch (ActivityNotFoundException missing) {
                Toast.makeText(activity, R.string.package_icon_failed, Toast.LENGTH_LONG).show();
            }
        });
        reset.setOnClickListener(view -> {
            choice.png = null;
            choice.preview.setImageDrawable(choice.current);
            reset.setVisibility(android.view.View.GONE);
        });
        return row;
    }

    /** The picker result: crop the image to the icon and show it in the open dialog. */
    static void iconPicked(Activity activity, Uri image) {
        IconChoice choice = iconChoice;
        if (choice == null || image == null) return;
        Context context = activity.getApplicationContext();
        new Thread(() -> {
            Bitmap rendered = null;
            byte[] png = null;
            try {
                Bitmap source = decode(context, image);
                rendered = render(source);
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                if (!rendered.compress(Bitmap.CompressFormat.PNG, 100, bytes)) throw new IOException("PNG encoding failed");
                png = bytes.toByteArray();
            } catch (Throwable failure) {
                android.util.Log.w("SaplingagentPackage", "Icon image unusable", failure);
            }
            Bitmap shown = rendered;
            byte[] result = png;
            activity.runOnUiThread(() -> {
                if (iconChoice != choice) return;
                if (result == null) {
                    Toast.makeText(activity, R.string.package_icon_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                choice.png = result;
                choice.preview.setImageDrawable(new AdaptiveIconDrawable(new ColorDrawable(Color.WHITE),
                    new BitmapDrawable(activity.getResources(), shown)));
                choice.reset.setVisibility(android.view.View.VISIBLE);
            });
        }, "saplingagent-icon").start();
    }

    /** Decodes the picked image at about 1024 pixels on its short side, upright. */
    private static Bitmap decode(Context context, Uri image) throws IOException {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), image), (decoder, info, source) -> {
                int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                int shortSide = Math.min(width, height);
                if (shortSide > 1024) {
                    float scale = 1024f / shortSide;
                    decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
                }
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = context.getContentResolver().openInputStream(image)) {
            BitmapFactory.decodeStream(input, null, bounds);
        }
        int sample = 1;
        while (Math.min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1024) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap bitmap;
        try (InputStream input = context.getContentResolver().openInputStream(image)) {
            bitmap = BitmapFactory.decodeStream(input, null, options);
        }
        if (bitmap == null) throw new IOException("Not an image");
        return bitmap;
    }

    /** The middle square of the image in the visible area of a 432-pixel adaptive icon layer. */
    private static Bitmap render(Bitmap source) {
        int width = source.getWidth(), height = source.getHeight();
        int side = Math.min(width, height);
        Rect from = new Rect((width - side) / 2, (height - side) / 2, (width - side) / 2 + side, (height - side) / 2 + side);
        int margin = (ICON_SIZE - ICON_VISIBLE) / 2;
        Bitmap icon = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888);
        new Canvas(icon).drawBitmap(source, from, new Rect(margin, margin, margin + ICON_VISIBLE, margin + ICON_VISIBLE),
            new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        return icon;
    }

    /** Shows the progress or the result again after the activity was recreated. */
    static void resume(Activity activity) {
        synchronized (LOCK) {
            if (running != null) {
                running.attach(activity);
                return;
            }
            if (finishedMessage != null) {
                String message = finishedMessage;
                File file = finishedFile;
                finishedMessage = null;
                finishedFile = null;
                showResult(activity, message, file);
            }
        }
    }

    static void detach(Activity activity) {
        synchronized (LOCK) {
            if (running != null && running.activity == activity) {
                running.dismissProgress();
                running.activity = null;
            }
        }
    }

    static String label(String base, String number, String suffix) {
        return base + "." + number + "-" + suffix;
    }

    static boolean validSuffix(String value) {
        if (value.isEmpty() || value.length() > 24) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isISOControl(c) || "/\\:*?\"<>|".indexOf(c) >= 0) return false;
        }
        return true;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    private void attach(Activity next) {
        main.post(() -> {
            if (progressDialog != null && activity == next && progressDialog.isShowing()) return;
            dismissProgress();
            activity = next;
            showProgress();
        });
    }

    private void showProgress() {
        if (activity == null || activity.isFinishing()) return;
        progressText = new TextView(activity);
        int padding = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        progressText.setPadding(padding, padding, padding, padding);
        progressText.setTextSize(15);
        progressText.setText(progress);
        progressDialog = new AlertDialog.Builder(activity).setTitle(R.string.package_title).setView(progressText)
            .setCancelable(false).create();
        progressDialog.show();
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void dismissProgress() {
        if (progressDialog != null) {
            try {
                progressDialog.dismiss();
            } catch (RuntimeException ignored) {
                // The window may already be gone with its activity.
            }
        }
        progressDialog = null;
        progressText = null;
    }

    private long lastUpdate;

    private void report(String text, boolean force) {
        progress = text + "\n\n" + context.getString(R.string.package_keep_open);
        long now = System.currentTimeMillis();
        if (!force && now - lastUpdate < 400) return;
        lastUpdate = now;
        main.post(() -> {
            if (progressText != null) progressText.setText(progress);
        });
    }

    private void start(String baseLabel, int number, String suffix, byte[] icon) {
        report(context.getString(R.string.package_preparing), true);
        main.post(this::showProgress);
        Thread worker = new Thread(() -> run(baseLabel, number, suffix, icon), "saplingagent-package");
        worker.start();
    }

    private void run(String baseLabel, int number, String suffix, byte[] icon) {
        PowerManager power = context.getSystemService(PowerManager.class);
        PowerManager.WakeLock wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Saplingagent:package");
        wake.acquire(2 * 60 * 60_000L);
        File work = new File(context.getFilesDir(), ".derive");
        String message;
        File output = null;
        try {
            output = build(baseLabel, number, suffix, icon, work);
            String size = Formatter.formatFileSize(context, output.length());
            boolean saved = saveToDownloads(output);
            message = context.getString(saved ? R.string.package_done : R.string.package_done_private, output.getName(), size);
        } catch (Throwable failure) {
            android.util.Log.e("SaplingagentPackage", "Packaging failed", failure);
            String reason = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            message = context.getString(R.string.package_failed, reason);
            output = null;
        } finally {
            try {
                StandaloneRuntime.erase(work.toPath());
            } catch (IOException ignored) {
                // Removed on the next run.
            }
            if (wake.isHeld()) wake.release();
        }
        String result = message;
        File file = output;
        main.post(() -> {
            dismissProgress();
            Activity current;
            synchronized (LOCK) {
                running = null;
                current = activity;
                if (current == null || current.isFinishing()) {
                    finishedMessage = result;
                    finishedFile = file;
                    return;
                }
            }
            current.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            showResult(current, result, file);
        });
    }

    private static void showResult(Activity activity, String message, File file) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity).setTitle(R.string.package_title).setMessage(message)
            .setNegativeButton(R.string.package_close, null);
        if (file != null && file.isFile()) builder.setPositiveButton(R.string.package_share, (dialog, which) -> share(activity, file));
        builder.show();
    }

    private static void share(Activity activity, File file) {
        Uri uri = ShareProvider.uri(activity, file);
        Intent send = new Intent(Intent.ACTION_SEND).setType(ShareProvider.TYPE).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(android.content.ClipData.newRawUri(file.getName(), uri));
        activity.startActivity(Intent.createChooser(send, activity.getString(R.string.package_share)));
    }

    private File build(String baseLabel, int number, String suffix, byte[] icon, File work) throws Exception {
        File files = context.getFilesDir();
        String folder = context.getString(R.string.project_folder);
        File rootfs = new File(files, ROOTFS);
        File project = new File(files, folder);
        File base = new File(context.getApplicationInfo().sourceDir);
        StandaloneRuntime.erase(work.toPath());
        if (!work.mkdirs()) throw new IOException("Could not create the packaging folder.");
        File outputs = ShareProvider.directory(context);
        StandaloneRuntime.erase(outputs.toPath());
        if (!outputs.mkdirs()) throw new IOException("Could not create the output folder.");
        long needed = base.length() * 3;
        long free = new StatFs(files.getPath()).getAvailableBytes();
        if (free < needed) throw new IOException(context.getString(R.string.package_no_space, Formatter.formatFileSize(context, needed - free)));

        KeyStore.PrivateKeyEntry key = signingKey();
        X509Certificate certificate = (X509Certificate) key.getCertificate();
        String signer = hex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
        String numberText = String.format(Locale.ROOT, "%02d", number);
        String label = label(baseLabel, numberText, suffix);
        String packageName = context.getPackageName() + ".d" + numberText + signer.substring(0, 6);

        Map<String, String> hostToGuest = new LinkedHashMap<>();
        for (String prefix : filesPrefixes(files)) {
            hostToGuest.put(prefix + "/" + ROOTFS, "");
            hostToGuest.put(prefix + "/" + folder, "/opt/saplingagent/" + folder);
        }

        File system = new File(work, "debian.tar.gz");
        long systemCrc;
        try (TarGzWriter tar = new TarGzWriter(system, hostToGuest)) {
            tar.addTree(rootfs.toPath(), new SystemFilter(folder, tar, this));
            tar.close();
            systemCrc = tar.crc();
        }
        File projectArchive = new File(work, "project.tar.gz");
        long projectCrc;
        try (TarGzWriter tar = new TarGzWriter(projectArchive, hostToGuest)) {
            tar.addTree(project.toPath(), new ProjectFilter(tar, this));
            tar.close();
            projectCrc = tar.crc();
        }

        report(context.getString(R.string.package_building, 0), true);
        PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        String iconEntry = icon == null ? null : iconEntry(context, base);
        byte[] manifest = AxmlPatcher.patch(ApkDeriver.readEntry(base, "AndroidManifest.xml"), context.getPackageName(), packageName, label,
            icon == null ? 0 : R.mipmap.ic_package_icon);
        JSONObject derivation = new JSONObject()
            .put("schemaVersion", 1).put("label", label).put("package", packageName).put("number", number)
            .put("createdAt", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.ROOT).format(new Date()))
            .put("signerSha256", signer).put("icon", icon == null ? "inherited" : "custom")
            .put("base", new JSONObject().put("label", baseLabel).put("package", context.getPackageName())
                .put("versionName", info.versionName).put("versionCode", info.versionCode))
            .put("removed", new org.json.JSONArray().put("local-secrets").put("/seed"));
        List<ApkDeriver.Entry> entries = new ArrayList<>();
        entries.add(new ApkDeriver.Entry("AndroidManifest.xml", manifest));
        entries.add(new ApkDeriver.Entry("assets/debian.tar.gz", system, systemCrc));
        entries.add(new ApkDeriver.Entry("assets/project.tar.gz", projectArchive, projectCrc));
        entries.add(new ApkDeriver.Entry("assets/derivation.json", (derivation.toString(2) + "\n").getBytes(StandardCharsets.UTF_8)));
        if (icon != null) entries.add(new ApkDeriver.Entry(iconEntry, icon));
        File unsigned = new File(work, "unsigned.apk");
        long total = base.length() + system.length() + projectArchive.length();
        long[] copied = { 0 };
        ApkDeriver.writeUnsigned(base, unsigned, entries, bytes -> {
            copied[0] += bytes;
            report(context.getString(R.string.package_building, (int) Math.min(99, copied[0] * 100 / Math.max(1, total))), false);
        });
        if (!system.delete() || !projectArchive.delete()) throw new IOException("Could not remove temporary archives.");

        report(context.getString(R.string.package_signing), true);
        File output = new File(outputs, fileName(label));
        File staged = new File(outputs, ".signing.apk");
        ApkDeriver.sign(unsigned, staged, key.getPrivateKey(), Collections.singletonList(certificate), MIN_SDK);
        if (!unsigned.delete()) throw new IOException("Could not remove the unsigned app.");
        if (!staged.renameTo(output)) throw new IOException("Could not move the signed app into place.");
        preferences(context).edit().putInt(NEXT_NUMBER, number + 1).apply();
        return output;
    }

    /** The APK entry of the replaceable icon image, as the resource table names it. */
    private static String iconEntry(Context context, File base) throws IOException {
        TypedValue value = new TypedValue();
        context.getResources().getValue(R.drawable.ic_package_image, value, true);
        String entry = value.string == null ? null : value.string.toString();
        if (entry == null || !entry.endsWith(".png")) throw new IOException("The icon image resource is missing.");
        ApkDeriver.readEntry(base, entry);
        return entry;
    }

    void packing(int text, String relative, long bytes) {
        report(context.getString(text, Formatter.formatFileSize(context, bytes)), false);
    }

    private boolean saveToDownloads(File file) throws IOException {
        if (Build.VERSION.SDK_INT < 29) return false;
        report(context.getString(R.string.package_saving), true);
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, file.getName());
        values.put(MediaStore.MediaColumns.MIME_TYPE, ShareProvider.TYPE);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Saplingagent");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Could not create the file in Downloads.");
        try (InputStream input = new FileInputStream(file); OutputStream output = resolver.openOutputStream(uri)) {
            if (output == null) throw new IOException("Could not write to Downloads.");
            ApkDeriver.copy(input, output, Long.MAX_VALUE, null);
        } catch (IOException | RuntimeException failure) {
            resolver.delete(uri, null, null);
            throw failure;
        }
        values.clear();
        values.put(MediaStore.MediaColumns.IS_PENDING, 0);
        resolver.update(uri, values, null, null);
        return true;
    }

    /** One RSA key per phone, kept in the Android Keystore (not exportable). */
    private static KeyStore.PrivateKeyEntry signingKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY_ALIAS)) {
            Calendar start = Calendar.getInstance();
            start.add(Calendar.DAY_OF_YEAR, -1);
            Calendar end = Calendar.getInstance();
            end.add(Calendar.YEAR, 30);
            KeyPairGenerator generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(new X500Principal("CN=Saplingagent derived app"))
                .setCertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis()))
                .setCertificateNotBefore(start.getTime()).setCertificateNotAfter(end.getTime())
                .build());
            generator.generateKeyPair();
        }
        KeyStore.Entry entry = store.getEntry(KEY_ALIAS, null);
        if (!(entry instanceof KeyStore.PrivateKeyEntry)) throw new IOException("The signing key is unavailable.");
        return (KeyStore.PrivateKeyEntry) entry;
    }

    /** The app's files directory as PRoot may have recorded it in symbolic links. */
    private List<String> filesPrefixes(File files) {
        List<String> prefixes = new ArrayList<>();
        prefixes.add(files.getPath());
        try {
            prefixes.add(files.getCanonicalPath());
        } catch (IOException ignored) {
            // The plain path is enough.
        }
        prefixes.add("/data/data/" + context.getPackageName() + "/files");
        prefixes.add("/data/user/0/" + context.getPackageName() + "/files");
        List<String> unique = new ArrayList<>();
        for (String prefix : prefixes) if (!unique.contains(prefix)) unique.add(prefix);
        return unique;
    }

    static String fileName(String label) {
        String safe = label.replaceAll("[/\\\\:*?\"<>|\\s]+", "_");
        return safe + ".apk";
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) text.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        return text.toString();
    }

    /** The Linux system: no kernel-provided or temporary contents, no download caches. */
    private static final class SystemFilter implements TarGzWriter.Filter {
        private final String mountPoint;
        private final TarGzWriter tar;
        private final AppPackager owner;

        SystemFilter(String folder, TarGzWriter tar, AppPackager owner) {
            this.mountPoint = "opt/saplingagent/" + folder;
            this.tar = tar;
            this.owner = owner;
        }

        @Override public boolean skip(String relative, boolean directory) {
            owner.packing(R.string.package_system, relative, tar.compressedBytes());
            return skipsSystem(relative);
        }

        @Override public boolean emptyDirectory(String relative) {
            return relative.equals("dev") || relative.equals("proc") || relative.equals("sys") || relative.equals("run")
                || relative.equals("tmp") || relative.equals(mountPoint);
        }

        @Override public byte[] replace(String relative) {
            return null;
        }
    }

    /**
     * Linux system paths left out of a derived app. seed/ holds a preset AI key
     * copy left by older preset builds: it is credentials, like local-secrets.
     */
    static boolean skipsSystem(String relative) {
        return relative.equals("seed") || relative.equals("root/.npm") || relative.equals("root/.cache");
    }

    /** Project paths left out of a derived app: local-secrets and runtime state. */
    static boolean skipsProject(String relative) {
        if (ProjectFilter.SKIPPED.contains(relative)) return true;
        return relative.startsWith(".runtime/") && relative.indexOf('/', 9) < 0
            && (relative.endsWith(".lock") || relative.endsWith(".flock"));
    }

    /** The project without local-secrets (AI accounts and keys) and runtime state. */
    private static final class ProjectFilter implements TarGzWriter.Filter {
        private static final List<String> SKIPPED = java.util.Arrays.asList(
            "local-secrets", ".cache", "logs", ".runtime/tmp", ".runtime/launcher-tmp", ".runtime/launcher-build",
            ".runtime/go-path", ".runtime/mcp-access", ".runtime/android-tools/staging", ".runtime/android-tools/cache",
            ".runtime/android-tools/locks", ".runtime/runtime-address.json", ".runtime/management-address.json",
            ".runtime/configuration-session.json", ".runtime/native-app-request.json", ".runtime/fixture-return-pids.jsonl");
        private final TarGzWriter tar;
        private final AppPackager owner;
        private final File root;

        ProjectFilter(TarGzWriter tar, AppPackager owner) {
            this.tar = tar;
            this.owner = owner;
            this.root = new File(owner.context.getFilesDir(), owner.context.getString(R.string.project_folder));
        }

        @Override public boolean skip(String relative, boolean directory) {
            owner.packing(R.string.package_project, relative, tar.compressedBytes());
            return skipsProject(relative);
        }

        @Override public boolean emptyDirectory(String relative) {
            return false;
        }

        /** Tool bindings compare exact mtimes; the archive keeps whole seconds. */
        @Override public byte[] replace(String relative) throws IOException {
            if (!relative.equals(".runtime/tool-bindings.json")) return null;
            byte[] original = Files.readAllBytes(new File(root, relative).toPath());
            try {
                JSONObject receipt = new JSONObject(new String(original, StandardCharsets.UTF_8));
                JSONObject tools = receipt.optJSONObject("tools");
                if (tools != null) {
                    for (Iterator<String> names = tools.keys(); names.hasNext(); ) {
                        JSONObject tool = tools.optJSONObject(names.next());
                        JSONObject fingerprint = tool == null ? null : tool.optJSONObject("fingerprint");
                        if (fingerprint == null || !fingerprint.has("real") || !fingerprint.has("modified")) continue;
                        long modified = (long) Math.floor(fingerprint.getDouble("modified") / 1000d) * 1000L;
                        fingerprint.put("modified", modified);
                    }
                }
                return (receipt.toString(2) + "\n").getBytes(StandardCharsets.UTF_8);
            } catch (org.json.JSONException damaged) {
                return original;
            }
        }
    }
}
