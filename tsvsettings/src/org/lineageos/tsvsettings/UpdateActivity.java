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
import android.text.format.Formatter;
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
 * Installs an update package that the user has put on the device, or a newer release from the internet: check, ask once, get it to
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

    /** On the main thread. */
    static boolean installing() {
        return UpdateFragment.sInstalling;
    }

    static String channel(Context context) {
        // Low: no sound.
        context.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,
                context.getString(R.string.update_title), NotificationManager.IMPORTANCE_LOW));
        return CHANNEL;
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
        String text = context.getString(R.string.update_failed);
        manager.notify(NOTIFICATION, new Notification.Builder(context, channel(context))
                .setSmallIcon(R.drawable.ic_update)
                .setContentTitle(context.getString(R.string.update_failed_title))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(context, 0, new Intent(context, UpdateActivity.class),
                        PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
    }

    /** Set when the recovery did not install the last update. */
    static String failedText(Context context) {
        return prefs(context).getLong(FAILED_ON, 0) == installedTime() ? context.getString(R.string.update_failed) : null;
    }

    /** A release has its name as build number, such as agile-alpaca-1. Any other build is a test build and keeps its number. */
    static String name(String number) {
        if (!number.matches("[a-z]+-[a-z]+-[0-9]{1,3}")) return number;
        StringBuilder name = new StringBuilder();
        for (String word : number.split("-")) {
            if (name.length() > 0) name.append(' ');
            name.append(Character.toUpperCase(word.charAt(0))).append(word, 1, word.length());
        }
        return name.toString();
    }

    static long installedTime() {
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
    static class Refused extends Exception {
        final int text;

        Refused(int text) {
            this.text = text;
        }
    }

    /** Gets the package to its place. */
    private interface Fetch {
        void run() throws Exception;
    }

    static Properties metadata(InputStream in) throws IOException, Refused {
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

    /** Returns the build time of a package for this device, in seconds. */
    static long buildTime(Properties meta) throws Refused {
        if (!Build.DEVICE.equals(meta.getProperty("pre-device"))) throw new Refused(R.string.update_other_device);
        try {
            return Long.parseLong(meta.getProperty("post-timestamp", ""));
        } catch (NumberFormatException e) {
            throw new Refused(R.string.update_no_package);
        }
    }

    private static long check(Properties meta) throws Refused {
        long time = buildTime(meta);
        if (time < installedTime()) throw new Refused(R.string.update_older);
        return time;
    }

    public static class UpdateFragment extends KeptPage {
        private Preference mPick;
        private Preference mOnline;
        // The question that is open, also after a rotation, and its window.
        private Runnable mQuestion;
        private AlertDialog mDialog;
        // An update that was confirmed goes on without its page. A second one would delete the package of the first, and a page
        // that is opened later has to show how it goes and how it ended. Used on the main thread only.
        private static final ArrayList<UpdateFragment> sPages = new ArrayList<>();
        private static boolean sInstalling;
        private static String sStatus;
        /** The status belongs to the row for the internet, not to the row for a file. */
        private static boolean sFromInternet;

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
            if (failedText(requireContext()) != null) mPick.setSummary(R.string.update_failed);
            mOnline = findPreference("update_online");
            // Of an update that ended together with its process.
            if (!sInstalling) deleteCopy();
            if (sStatus != null) busy(sFromInternet, sInstalling, sStatus);
            mOnline.setOnPreferenceClickListener(p -> {
                if (!mBusy) look();
                return true;
            });
            mPick.setOnPreferenceClickListener(p -> {
                if (!mBusy) ((UpdateActivity) requireActivity()).mPicker.launch(
                        new String[] {"application/zip", "application/octet-stream"});
                return true;
            });
        }

        private void onPicked(Uri uri) {
            if (uri == null || mBusy || sInstalling) return;
            sStatus = null;
            busy(false, true, getString(R.string.update_checking));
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
                        String version = version(meta.getProperty("post-build-incremental", ""), time);
                        question(() -> ask(false, getString(R.string.update_ask_text, version,
                                version(Build.VERSION.INCREMENTAL, installedTime())),
                                () -> install(app, null, () -> move(app, uri))));
                    });
                } catch (Refused e) {
                    ui(() -> busy(false, false, getString(e.text)));
                } catch (Exception e) {
                    Log.e(TAG, "update file not readable", e);
                    ui(() -> busy(false, false, getString(R.string.update_unreadable)));
                }
            }, "tsv-update").start();
        }

        /** Looks for a newer release. */
        private void look() {
            if (sInstalling) return;
            sStatus = null;
            busy(true, true, getString(R.string.update_looking));
            Context app = requireContext().getApplicationContext();
            new Thread(() -> {
                try {
                    OnlineUpdate.Release release = OnlineUpdate.find(app);
                    ui(() -> {
                        if (release == null) {
                            busy(true, false, getString(R.string.update_newest));
                            return;
                        }
                        question(() -> ask(true, getString(R.string.update_online_ask_text,
                                version(release.number(), release.time()), version(Build.VERSION.INCREMENTAL, installedTime()),
                                Formatter.formatShortFileSize(app, release.size())),
                                () -> install(app, release)));
                    });
                } catch (Refused e) {
                    ui(() -> busy(true, false, getString(e.text)));
                } catch (OnlineUpdate.Limited e) {
                    Log.w(TAG, "no answer about a new version", e);
                    ui(() -> busy(true, false, e.message(app)));
                } catch (Exception e) {
                    Log.w(TAG, "no answer about a new version", e);
                    ui(() -> busy(true, false, getString(R.string.update_no_answer)));
                }
            }, "tsv-update").start();
        }

        private void question(Runnable question) {
            mQuestion = question;
            // Not on a page that is stopped: onStart() asks then.
            if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) mQuestion.run();
        }

        private void ask(boolean online, String text, Runnable yes) {
            mDialog = new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.update_ask_title)
                    .setMessage(text)
                    .setPositiveButton(R.string.update_install, (d, w) -> {
                        mQuestion = null;
                        closeDialog();
                        yes.run();
                    })
                    .setNegativeButton(android.R.string.cancel, (d, w) -> cancel(online))
                    .setOnCancelListener(d -> cancel(online))
                    .show();
        }

        private void cancel(boolean online) {
            mQuestion = null;
            closeDialog();
            busy(online, false, getString(online ? R.string.update_online_summary : R.string.update_pick_summary));
        }

        /**
         * Moves the file: /data has no room for a package twice. Takes the last piece of the file each time and then cuts
         * it off, so that only one piece is there twice. A file that cannot be changed is copied.
         */
        private static void move(Context app, Uri uri) throws IOException, Refused {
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
                    status(false, true, app.getString(R.string.update_copying, percent));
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

        static void install(Context app, OnlineUpdate.Release release) {
            install(app, release, () -> {
                deleteCopy();
                try {
                    OnlineUpdate.download(release, PACKAGE, RESERVE,
                            percent -> {
                                status(true, true, app.getString(R.string.update_downloading, percent));
                                RomUpdateService.progress(app, "downloading", percent, "");
                            });
                } catch (OnlineUpdate.Limited e) {
                    throw e;
                } catch (IOException e) {
                    Log.w(TAG, "download", e);
                    throw new Refused(R.string.update_no_download);
                }
            });
        }

        /** Gets the package, checks it and restarts into the recovery. One at a time. On the main thread. A file has no release. */
        private static void install(Context app, OnlineUpdate.Release release, Fetch fetch) {
            if (sInstalling) return;
            sInstalling = true;
            boolean online = release != null;
            status(online, true, online ? app.getString(R.string.update_downloading, 0) : app.getString(R.string.update_checking));
            UpdateKeeper.start(app);
            new Thread(() -> {
                // The result of an earlier update must not stay while this one runs.
                prefs(app).edit().clear().apply();
                RomUpdateService.progress(app, online ? "downloading" : "installing", -1, "");
                app.getSystemService(NotificationManager.class).cancel(NOTIFICATION);
                try {
                    fetch.run();
                    status(online, true, app.getString(online ? R.string.update_verifying : R.string.update_checking));
                    RomUpdateService.progress(app, "verifying", -1, "");
                    RecoverySystem.verifyPackage(PACKAGE, null, null);
                    // Again, now that the signature is known to be good.
                    long time;
                    try (InputStream in = new FileInputStream(PACKAGE)) {
                        Properties meta = metadata(in);
                        time = check(meta);
                        // A good signature is not enough: an older release has one too.
                        if (online && (time != release.time()
                                || !release.number().equals(meta.getProperty("post-build-incremental")))) {
                            throw new Refused(R.string.update_other_release);
                        }
                    }
                    status(online, true, app.getString(R.string.update_starting));
                    RomUpdateService.progress(app, "installing", -1, "");
                    prefs(app).edit().clear().putLong(FROM, installedTime()).putLong(TO, time).commit();
                    // Prepares the package during the shutdown and restarts into the recovery.
                    RecoverySystem.installPackage(app, PACKAGE);
                } catch (Refused e) {
                    deleteCopy();
                    failed(app, online, app.getString(e.text));
                } catch (OnlineUpdate.Limited e) {
                    Log.w(TAG, "download", e);
                    deleteCopy();
                    failed(app, online, e.message(app));
                } catch (GeneralSecurityException e) {
                    Log.w(TAG, "signature", e);
                    deleteCopy();
                    failed(app, online, app.getString(R.string.update_not_signed));
                } catch (Exception e) {
                    Log.e(TAG, "update not started", e);
                    prefs(app).edit().clear().commit();
                    deleteCopy();
                    failed(app, online, app.getString(R.string.update_not_started));
                }
            }, "tsv-update").start();
        }

        private static void failed(Context app, boolean online, String text) {
            status(online, false, text);
            RomUpdateService.progress(app, "failed", -1, text);
        }

        /** How the update goes, on every page that is open now. */
        private static void status(boolean online, boolean installing, String text) {
            new Handler(Looper.getMainLooper()).post(() -> {
                sInstalling = installing;
                sFromInternet = online;
                sStatus = text;
                if (!installing) UpdateKeeper.stop();
                for (UpdateFragment page : sPages) page.busy(online, installing, text);
            });
        }

        private void busy(boolean online, boolean on, String text) {
            if (sInstalling) {
                online = sFromInternet;
                on = true;
                text = sStatus;
            }
            mBusy = on;
            mPick.setEnabled(!on);
            mOnline.setEnabled(!on);
            (online ? mOnline : mPick).setSummary(text);
            (online ? mPick : mOnline).setSummary(online ? R.string.update_pick_summary : R.string.update_online_summary);
            keepScreenOn();
        }

        /** Runs on the main thread, when the page is still there. */
        private void ui(Runnable r) {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (isAdded()) r.run();
            });
        }

        private String version(String number, long time) {
            String name = name(number);
            return (name.equals(number) ? getString(R.string.update_test_build) : name) + " (" + date(time) + ")";
        }

        private String date(long seconds) {
            Date d = new Date(seconds * 1000);
            return DateFormat.getLongDateFormat(requireContext()).format(d) + " "
                    + DateFormat.getTimeFormat(requireContext()).format(d);
        }
    }
}
