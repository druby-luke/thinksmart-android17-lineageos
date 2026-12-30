/*
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.tsvsettings;

import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.RecoverySystem;
import android.os.SystemProperties;
import android.provider.DocumentsContract;
import android.system.ErrnoException;
import android.system.Os;
import android.text.format.DateFormat;
import android.util.Log;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.Lifecycle;
import androidx.preference.Preference;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Date;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Installs an update package that the user has put on the device: check, ask once, move it to
 * the place where the recovery reads it, check the signature and restart into the recovery.
 * Nothing on the system partitions changes before the restart.
 * This app runs as the system user, which has the RECOVERY permission: do not ask for it in the manifest. Android does
 * not start when a privileged app asks for it without an entry in the allowlist.
 */
public class UpdateActivity extends CollapsingToolbarBaseActivity {
    private static final String TAG = "TsvSettings";
    /** The recovery reads the package from here through the block map that uncrypt makes. */
    private static final File PACKAGE = new File("/data/ota_package/tsv-update.zip");
    private static final String METADATA = "META-INF/com/android/metadata";
    private static final long PIECE = 32L << 20;
    /** Left free on /data. */
    private static final long RESERVE = 200L << 20;
    private static final String CHANNEL = "update";
    private static final int NOTIFICATION = 1;
    /** Build times: of the version that starts an update, of the package, and of the version that an update did not replace. */
    private static final String FROM = "from";
    private static final String TO = "to";
    private static final String FAILED_ON = "failed_on";

    /** Removes the package: when it is refused, and at every start of Android. */
    static void deleteCopy() {
        if (PACKAGE.exists() && !PACKAGE.delete()) Log.w(TAG, "could not delete " + PACKAGE);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("update", Context.MODE_PRIVATE);
    }

    /** At every start of Android: say it when the recovery did not install the package. It gives no answer itself. */
    static void reportResult(Context context) {
        SharedPreferences prefs = prefs(context);
        long from = prefs.getLong(FROM, 0);
        long to = prefs.getLong(TO, 0);
        if (from == 0) return;
        SharedPreferences.Editor edit = prefs.edit().clear();
        // With the same version again there is no way to tell.
        boolean failed = from != to && installedTime() == from;
        if (failed) edit.putLong(FAILED_ON, from);
        edit.apply();
        if (!failed) return;
        Log.w(TAG, "the recovery did not install the update, see /cache/recovery/last_log");
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        // Low: no sound.
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, context.getString(R.string.update_title),
                NotificationManager.IMPORTANCE_LOW));
        String text = context.getString(R.string.update_failed);
        manager.notify(NOTIFICATION, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_update)
                .setContentTitle(context.getString(R.string.update_failed_title))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(context, 0, new Intent(context, UpdateActivity.class),
                        PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
    }

    private static long installedTime() {
        return SystemProperties.getLong("ro.build.date.utc", 0);
    }

    // Of the activity and not of the page: a page that stays would not get the file after a rotation.
    private final ActivityResultLauncher<String[]> mPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::onPicked);

    private void onPicked(Uri uri) {
        if (getSupportFragmentManager().findFragmentById(com.android.settingslib.collapsingtoolbar.R.id.content_frame)
                instanceof UpdateFragment page) page.onPicked(uri);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame, new UpdateFragment())
                    .commit();
        }
    }

    /** A refusal with a text for the user. */
    private static class Refused extends Exception {
        final int text;

        Refused(int text) {
            this.text = text;
        }
    }

    public static class UpdateFragment extends KeptPage {
        private Preference mPick;
        // The question that is open, also after a rotation, and its window.
        private Runnable mQuestion;
        private AlertDialog mDialog;
        // An update that was confirmed goes on without its page. A second one would delete the package of the first, and a page
        // that is opened later has to show how it goes and how it ended. Used on the main thread only.
        private static final ArrayList<UpdateFragment> sPages = new ArrayList<>();
        private static boolean sInstalling;
        private static String sStatus;

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            sPages.add(this);
        }

        @Override
        public void onStart() {
            super.onStart();
            if (mQuestion != null) mQuestion.run();
        }

        @Override
        public void onStop() {
            // Its window goes with the activity. onStart() asks again.
            closeDialog();
            super.onStop();
        }

        private void closeDialog() {
            if (mDialog != null) mDialog.dismiss();
            mDialog = null;
        }

        @Override
        public void onDestroy() {
            sPages.remove(this);
            super.onDestroy();
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.update, rootKey);
            Preference installed = findPreference("update_installed");
            installed.setSummary(version(Build.VERSION.INCREMENTAL, installedTime()));
            mPick = findPreference("update_pick");
            if (prefs(requireContext()).getLong(FAILED_ON, 0) == installedTime()) mPick.setSummary(R.string.update_failed);
            if (sStatus != null) busy(sInstalling, sStatus);
            mPick.setOnPreferenceClickListener(p -> {
                if (!mBusy) ((UpdateActivity) requireActivity()).mPicker.launch(
                        new String[] {"application/zip", "application/octet-stream"});
                return true;
            });
        }

        private void onPicked(Uri uri) {
            if (uri == null || mBusy || sInstalling) return;
            sStatus = null;
            busy(true, getString(R.string.update_checking));
            Context app = requireContext().getApplicationContext();
            new Thread(() -> {
                try {
                    // The metadata is the first entry of a package: this reads only the start of the file.
                    Properties meta;
                    try (InputStream in = app.getContentResolver().openInputStream(uri)) {
                        meta = metadata(in);
                    }
                    long time = check(meta);
                    ui(() -> {
                        mQuestion = () -> ask(app, uri, version(meta.getProperty("post-build-incremental", ""), time));
                        // Not on a page that is stopped: onStart() asks then.
                        if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) mQuestion.run();
                    });
                } catch (Refused e) {
                    ui(() -> busy(false, getString(e.text)));
                } catch (Exception e) {
                    Log.e(TAG, "update file not readable", e);
                    ui(() -> busy(false, getString(R.string.update_unreadable)));
                }
            }, "tsv-update").start();
        }

        private void ask(Context app, Uri uri, String version) {
            mDialog = new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.update_ask_title)
                    .setMessage(getString(R.string.update_ask_text, version,
                            version(Build.VERSION.INCREMENTAL, installedTime())))
                    .setPositiveButton(R.string.update_install, (d, w) -> {
                        mQuestion = null;
                        closeDialog();
                        install(app, uri);
                    })
                    .setNegativeButton(android.R.string.cancel, (d, w) -> cancel())
                    .setOnCancelListener(d -> cancel())
                    .show();
        }

        private void cancel() {
            mQuestion = null;
            closeDialog();
            busy(false, getString(R.string.update_pick_summary));
        }

        private static Properties metadata(InputStream in) throws IOException, Refused {
            Properties meta = new Properties();
            if (in == null) throw new IOException("no stream");
            ZipInputStream zip = new ZipInputStream(in);
            ZipEntry entry = zip.getNextEntry();
            if (entry == null || !METADATA.equals(entry.getName())) throw new Refused(R.string.update_no_package);
            for (String line : new String(zip.readNBytes(1 << 16), StandardCharsets.UTF_8).split("\n")) {
                int i = line.indexOf('=');
                if (i > 0) meta.setProperty(line.substring(0, i), line.substring(i + 1).trim());
            }
            return meta;
        }

        /** Returns the build time of the package, in seconds. */
        private static long check(Properties meta) throws Refused {
            if (!Build.DEVICE.equals(meta.getProperty("pre-device"))) throw new Refused(R.string.update_other_device);
            long time;
            try {
                time = Long.parseLong(meta.getProperty("post-timestamp", ""));
            } catch (NumberFormatException e) {
                throw new Refused(R.string.update_no_package);
            }
            if (time < installedTime()) throw new Refused(R.string.update_older);
            return time;
        }

        /**
         * Moves the file: /data has no room for a package twice. Takes the last piece of the file each time and then cuts
         * it off, so that only one piece is there twice. A file that cannot be changed is copied.
         */
        private void move(Context app, Uri uri) throws IOException, Refused {
            deleteCopy();
            ParcelFileDescriptor fd;
            boolean move = true;
            try {
                fd = app.getContentResolver().openFileDescriptor(uri, "rw");
            } catch (IOException | SecurityException | UnsupportedOperationException e) {
                Log.i(TAG, "file is read-only, copying it", e);
                fd = app.getContentResolver().openFileDescriptor(uri, "r");
                move = false;
            }
            if (fd == null) throw new IOException("no file");
            try (ParcelFileDescriptor source = fd;
                    FileInputStream in = new FileInputStream(source.getFileDescriptor());
                    FileOutputStream out = new FileOutputStream(PACKAGE)) {
                FileChannel from = in.getChannel();
                FileChannel to = out.getChannel();
                long size = source.getStatSize();
                if (size <= 0) throw new IOException("size not known");
                if ((move ? PIECE : size) + RESERVE > PACKAGE.getParentFile().getUsableSpace()) {
                    throw new Refused(R.string.update_no_space);
                }
                for (long end = size; end > 0; ) {
                    long start = (end - 1) / PIECE * PIECE;
                    to.position(start);
                    for (long at = start; at < end; ) {
                        long n = from.transferTo(at, end - at, to);
                        if (n <= 0) throw new IOException("short read at " + at);
                        at += n;
                    }
                    out.getFD().sync();
                    if (move) {
                        try {
                            Os.ftruncate(source.getFileDescriptor(), start);
                        } catch (ErrnoException e) {
                            throw new IOException(e);
                        }
                    }
                    end = start;
                    int percent = (int) ((size - end) * 100 / size);
                    status(true, app.getString(R.string.update_copying, percent));
                }
            }
            if (move) {
                try {
                    DocumentsContract.deleteDocument(app.getContentResolver(), uri);
                } catch (Exception e) {
                    Log.w(TAG, "empty file left behind", e);
                }
            }
        }

        private void install(Context app, Uri uri) {
            if (sInstalling) {
                busy(true, null);
                return;
            }
            sInstalling = true;
            status(true, getString(R.string.update_checking));
            new Thread(() -> {
                // The result of an earlier update must not stay while this one runs.
                prefs(app).edit().clear().apply();
                app.getSystemService(NotificationManager.class).cancel(NOTIFICATION);
                try {
                    move(app, uri);
                    status(true, app.getString(R.string.update_checking));
                    RecoverySystem.verifyPackage(PACKAGE, null, null);
                    // Again, now that the signature is known to be good.
                    long time;
                    try (InputStream in = new FileInputStream(PACKAGE)) {
                        time = check(metadata(in));
                    }
                    status(true, app.getString(R.string.update_starting));
                    prefs(app).edit().clear().putLong(FROM, installedTime()).putLong(TO, time).commit();
                    // Prepares the package during the shutdown and restarts into the recovery.
                    RecoverySystem.installPackage(app, PACKAGE);
                } catch (Refused e) {
                    deleteCopy();
                    status(false, app.getString(e.text));
                } catch (GeneralSecurityException e) {
                    Log.w(TAG, "signature", e);
                    deleteCopy();
                    status(false, app.getString(R.string.update_not_signed));
                } catch (Exception e) {
                    Log.e(TAG, "update not started", e);
                    prefs(app).edit().clear().commit();
                    deleteCopy();
                    status(false, app.getString(R.string.update_not_started));
                }
            }, "tsv-update").start();
        }

        /** How the update goes, on every page that is open now. */
        private static void status(boolean installing, String text) {
            new Handler(Looper.getMainLooper()).post(() -> {
                sInstalling = installing;
                sStatus = text;
                for (UpdateFragment page : sPages) page.busy(installing, text);
            });
        }

        private void busy(boolean on, String text) {
            if (sInstalling) {
                on = true;
                text = sStatus;
            }
            mBusy = on;
            mPick.setEnabled(!on);
            mPick.setSummary(text);
            keepScreenOn();
        }

        /** Runs on the main thread, when the page is still there. */
        private void ui(Runnable r) {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (isAdded()) r.run();
            });
        }

        /** A release has its name as build number, such as agile-alpaca-1. Any other build is a test build. */
        private String version(String number, long time) {
            StringBuilder name = new StringBuilder();
            if (number.matches("[a-z]+-[a-z]+-[0-9]{1,3}")) {
                for (String word : number.split("-")) {
                    if (name.length() > 0) name.append(' ');
                    name.append(Character.toUpperCase(word.charAt(0))).append(word, 1, word.length());
                }
            } else {
                name.append(getString(R.string.update_test_build));
            }
            return name + " (" + date(time) + ")";
        }

        private String date(long seconds) {
            Date d = new Date(seconds * 1000);
            return DateFormat.getLongDateFormat(requireContext()).format(d) + " "
                    + DateFormat.getTimeFormat(requireContext()).format(d);
        }
    }
}
