/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.tsvsettings;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.text.format.DateFormat;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Date;
import java.util.HexFormat;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;

/**
 * Fetches the newest official Kiosk Satellite from its maker, when the user asks for it, and
 * installs it unchanged. The app is not part of this system.
 */
final class KioskInstaller {
    private static final String TAG = "TsvSettings";
    private static final String RELEASE =
            "https://api.github.com/repos/jxlarrea/kiosk-satellite/releases/latest";
    private static final String DOWNLOADS =
            "https://github.com/jxlarrea/kiosk-satellite/releases/download/";
    private static final String SUFFIX = ".arm64-v8a.apk";
    private static final String ACTION_RESULT = "org.lineageos.tsvsettings.KIOSK_INSTALLED";
    private static final int TIMEOUT_MS = 20_000;
    private static final long MAX_SIZE = 500L << 20;

    /** A failure with a text for the user. */
    static class Failed extends Exception {
        final int text;
        /** For the text with a time in it: when it works again. Otherwise 0. */
        final long until;

        Failed(int text) {
            this(text, 0);
        }

        Failed(int text, long until) {
            this.text = text;
            this.until = until;
        }

        String message(Context context) {
            if (until == 0) return context.getString(text);
            return context.getString(text,
                    DateFormat.getTimeFormat(context).format(new Date(until)));
        }
    }

    /** One at a time: every run uses the same file, and the page can be opened twice. */
    private static final AtomicBoolean RUNNING = new AtomicBoolean();

    private KioskInstaller() {}

    /** The last failure, or null: a page that was opened later shows it too. */
    private static volatile Failed sFailure;

    static Failed failure() {
        Failed failure = sFailure;
        // "Try again after 14:05" says nothing any more once it is later than that.
        if (failure != null && failure.until != 0 && System.currentTimeMillis() >= failure.until) return null;
        return failure;
    }

    static boolean running() {
        return RUNNING.get();
    }

    private static File file(Context context) {
        return new File(context.getCacheDir(), "kiosk-satellite.apk");
    }

    /**
     * What an interrupted attempt left behind. Called when the page opens and at every start of
     * Android. Does nothing while an attempt runs.
     */
    static void cleanUp(Context context) {
        if (!RUNNING.compareAndSet(false, true)) return;
        try {
            remove(context);
        } finally {
            RUNNING.set(false);
        }
    }

    private static void remove(Context context) {
        File apk = file(context);
        if (apk.exists() && !apk.delete()) Log.w(TAG, "could not delete " + apk);
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        for (PackageInstaller.SessionInfo session : installer.getMySessions()) {
            if (!KioskPermissions.PACKAGE.equals(session.getAppPackageName())) continue;
            try {
                installer.abandonSession(session.getSessionId());
            } catch (RuntimeException e) {
                Log.w(TAG, "session not removed", e);
            }
        }
    }

    /** Downloads, checks and installs. Takes minutes: not for the main thread. */
    static void run(Context context, IntConsumer percent) throws Failed {
        if (!RUNNING.compareAndSet(false, true)) throw new Failed(R.string.kiosk_grant_busy);
        sFailure = null;
        try {
            attempt(context, percent);
        } catch (Failed e) {
            sFailure = e;
            throw e;
        } finally {
            RUNNING.set(false);
        }
    }

    private static void attempt(Context context, IntConsumer percent) throws Failed {
        File apk = file(context);
        try {
            remove(context);
            byte[] hash = download(context, apk, percent);
            checkCertificate(context, apk);
            install(context, apk, hash);
        } catch (SSLException e) {
            // A wrong clock is the usual reason on a device that has just been installed.
            Log.w(TAG, "no safe connection", e);
            throw new Failed(R.string.kiosk_install_no_ssl);
        } catch (IOException | JSONException e) {
            Log.w(TAG, "download", e);
            throw new Failed(R.string.kiosk_install_no_network);
        } catch (GeneralSecurityException | InterruptedException | RuntimeException e) {
            Log.w(TAG, "install", e);
            throw new Failed(R.string.kiosk_install_failed);
        } finally {
            remove(context);
        }
    }

    private static HttpsURLConnection open(String url) throws IOException, Failed {
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        c.setRequestProperty("User-Agent", "ThinkSmartSettings");
        if (c.getResponseCode() != HttpsURLConnection.HTTP_OK) {
            int code = c.getResponseCode();
            long until = RateLimit.until(code, c);
            c.disconnect();
            if (until != 0) throw new Failed(R.string.kiosk_install_limited, until);
            throw new IOException("HTTP " + code);
        }
        return c;
    }

    private static JSONObject newest() throws IOException, JSONException, Failed {
        HttpsURLConnection c = open(RELEASE);
        try (InputStream in = c.getInputStream()) {
            JSONArray assets = new JSONObject(new String(in.readNBytes(4 << 20),
                    StandardCharsets.UTF_8)).getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                if (asset.getString("name").endsWith(SUFFIX)) return asset;
            }
        } finally {
            c.disconnect();
        }
        throw new Failed(R.string.kiosk_install_not_found);
    }

    /** Returns the hash of what was written. */
    private static byte[] download(Context context, File apk, IntConsumer percent)
            throws IOException, JSONException, GeneralSecurityException, Failed {
        JSONObject asset = newest();
        String url = asset.getString("browser_download_url");
        String wanted = asset.optString("digest");
        long size = asset.getLong("size");
        if (!url.startsWith(DOWNLOADS) || !wanted.startsWith("sha256:")
                || size <= 0 || size > MAX_SIZE) {
            throw new Failed(R.string.kiosk_install_not_found);
        }
        // The file itself, the copy of the installer and what Android unpacks from it.
        if (context.getCacheDir().getUsableSpace() < size * 5 / 2) {
            throw new Failed(R.string.kiosk_install_no_space);
        }
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        HttpsURLConnection c = open(url);
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(apk)) {
            byte[] buffer = new byte[1 << 16];
            long done = 0;
            int shown = -1;
            for (int n; (n = in.read(buffer)) > 0; ) {
                done += n;
                if (done > size) break;
                digest.update(buffer, 0, n);
                out.write(buffer, 0, n);
                int now = (int) (done * 100 / size);
                if (now != shown) percent.accept(shown = now);
            }
            if (done < size) throw new IOException("stopped at " + done + " of " + size);
        } finally {
            c.disconnect();
        }
        byte[] hash = digest.digest();
        if (!wanted.equalsIgnoreCase("sha256:" + HexFormat.of().formatHex(hash))) {
            throw new Failed(R.string.kiosk_install_damaged);
        }
        return hash;
    }

    private static void checkCertificate(Context context, File apk)
            throws GeneralSecurityException, Failed {
        PackageInfo info = context.getPackageManager().getPackageArchiveInfo(apk.getPath(),
                PackageManager.GET_SIGNING_CERTIFICATES);
        SigningInfo signing = info == null ? null : info.signingInfo;
        if (signing != null && KioskPermissions.PACKAGE.equals(info.packageName)
                && !signing.hasMultipleSigners()) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Signature signer : signing.getApkContentsSigners()) {
                if (KioskPermissions.CERTIFICATE.equals(
                        HexFormat.of().formatHex(digest.digest(signer.toByteArray())))) {
                    return;
                }
            }
        }
        throw new Failed(R.string.kiosk_install_unofficial);
    }

    private static void install(Context context, File apk, byte[] hash)
            throws GeneralSecurityException, InterruptedException, Failed {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(KioskPermissions.PACKAGE);
        params.setSize(apk.length());
        BlockingQueue<Integer> result = new ArrayBlockingQueue<>(1);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                Log.i(TAG, "Kiosk Satellite: "
                        + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
                result.offer(intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                        PackageInstaller.STATUS_FAILURE));
            }
        };
        context.registerReceiver(receiver, new IntentFilter(ACTION_RESULT),
                Context.RECEIVER_NOT_EXPORTED);
        try (PackageInstaller.Session session =
                installer.openSession(installer.createSession(params))) {
            try (InputStream in = new FileInputStream(apk);
                    OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                // Again: only what was downloaded and checked may reach the installer.
                DigestInputStream checked =
                        new DigestInputStream(in, MessageDigest.getInstance("SHA-256"));
                checked.transferTo(out);
                session.fsync(out);
                if (!MessageDigest.isEqual(hash, checked.getMessageDigest().digest())) {
                    throw new Failed(R.string.kiosk_install_damaged);
                }
            }
            session.commit(PendingIntent.getBroadcast(context, 0,
                    new Intent(ACTION_RESULT).setPackage(context.getPackageName()),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE)
                    .getIntentSender());
            Integer status = result.poll(5, TimeUnit.MINUTES);
            if (status == null || status != PackageInstaller.STATUS_SUCCESS) {
                throw new Failed(R.string.kiosk_install_failed);
            }
        } catch (IOException e) {
            // Storage, not the network.
            Log.w(TAG, "install", e);
            throw new Failed(R.string.kiosk_install_failed);
        } finally {
            context.unregisterReceiver(receiver);
        }
    }
}
