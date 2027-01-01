/*
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.tsvsettings;

import android.app.Service;
import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import me.jxl.kiosk.rom.IRomUpdateService;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

/**
 * Lets Kiosk Satellite show and start our updates, and through it Home Assistant. Runs only while that app is connected to it.
 * Interface: https://kiosksatellite.com/docs/custom-roms/
 */
public class RomUpdateService extends Service {
    /** Not earlier after a refusal, also when the clock of the device is ahead. */
    private static final long LIMITED_WAIT_MS = 5 * 60_000;
    private static final String TAG = "TsvSettings";
    private static final int FIRST_TRIES = 40;
    private static final int FIRST_WAIT_MS = 15_000;
    private static final String CHANGED = "me.jxl.kiosk_satellite.rom.SYSTEM_UPDATE_CHANGED";

    // Of the last check and of the update that runs. Lost with the process: the first status() checks again.
    private static OnlineUpdate.Release sFound;
    private static boolean sChecking;
    /** Goes up with another feed: the answer of the one before does not count any more. */
    private static int sFeed;
    private static boolean sAsked;
    private static String sCheckError = "";
    /** From this time sCheckError is no longer true, or 0. */
    private static long sCheckErrorUntil;
    private static long sChecked;
    private static String sState = "idle";
    private static int sPercent = -1;
    private static String sError = "";

    /** How an update goes, also one that was started on our own page. */
    static void progress(Context context, String state, int percent, String error) {
        synchronized (RomUpdateService.class) {
            sState = state;
            sPercent = percent;
            sError = error;
        }
        changed(context);
    }

    static void changed(Context context) {
        context.sendBroadcast(new Intent(CHANGED).setPackage(KioskPermissions.PACKAGE));
    }

    private static boolean installing() {
        return !sState.equals("idle") && !sState.equals("failed");
    }

    /** Returns the number of the feed to look at, or -1 when a check or an update runs. */
    private static int startCheck() {
        synchronized (RomUpdateService.class) {
            if (sChecking || installing()) return -1;
            sChecking = true;
            sAsked = true;
            return sFeed;
        }
    }

    /** Once GitHub answers again, the text with the time goes and lookFirst() may look again. */
    private static void forgetLimit() {
        synchronized (RomUpdateService.class) {
            if (sCheckErrorUntil == 0 || sChecking || System.currentTimeMillis() < sCheckErrorUntil) return;
            sCheckErrorUntil = 0;
            sCheckError = "";
            sAsked = false;
        }
    }

    /** Once, and again as long as there is no answer: right after a start the network is often not there yet. */
    private static void lookFirst(Context app) {
        int feed;
        synchronized (RomUpdateService.class) {
            if (sAsked) return;
            feed = startCheck();
        }
        if (feed < 0) return;
        new Thread(() -> {
            boolean again = look(app, feed);
            for (int i = 0; again && i < FIRST_TRIES; i++) {
                SystemClock.sleep(FIRST_WAIT_MS);
                synchronized (RomUpdateService.class) {
                    if (feed != sFeed || sCheckError.isEmpty() && !sChecking) return;
                    if (startCheck() < 0) continue;
                }
                again = look(app, feed);
            }
        }, "tsv-update-first").start();
    }

    /** Returns whether it makes sense to try again soon: there was no answer at all. */
    private static boolean look(Context app, int feed) {
        boolean again = false;
        changed(app);
        OnlineUpdate.Release found = null;
        String error = "";
        long until = 0;
        try {
            found = OnlineUpdate.find(app);
        } catch (UpdateActivity.Refused e) {
            error = app.getString(e.text);
        } catch (OnlineUpdate.Limited e) {
            Log.w(TAG, "no answer about a new version", e);
            error = e.message(app);
            until = Math.max(e.until, System.currentTimeMillis() + LIMITED_WAIT_MS);
        } catch (Exception e) {
            Log.w(TAG, "no answer about a new version", e);
            again = e instanceof IOException && !(e instanceof OnlineUpdate.Final) && !(e instanceof OnlineUpdate.Busy);
            error = app.getString(R.string.update_no_answer);
        }
        synchronized (RomUpdateService.class) {
            if (feed != sFeed) return false;
            sChecking = false;
            sCheckError = error;
            sCheckErrorUntil = until;
            // Without an answer the last one stays.
            if (error.isEmpty()) {
                sFound = found;
                sChecked = System.currentTimeMillis();
            }
        }
        changed(app);
        return again;
    }

    private final IRomUpdateService.Stub mBinder = new IRomUpdateService.Stub() {
        @Override
        public String status() {
            forgetLimit();
            // The app itself waits 12 hours: it expects that the system looks after every start.
            if (allowed()) lookFirst(getApplicationContext());
            String notInstalled = UpdateActivity.failedText(RomUpdateService.this);
            synchronized (RomUpdateService.class) {
                String current = UpdateActivity.name(Build.VERSION.INCREMENTAL);
                boolean checking = sChecking && !installing();
                boolean failedBefore = !checking && sState.equals("idle") && notInstalled != null;
                try {
                    JSONObject status = new JSONObject()
                            .put("current", current)
                            .put("latest", sFound == null ? current : UpdateActivity.name(sFound.number()))
                            .put("available", sFound != null)
                            .put("notes", sFound == null ? "" : sFound.notes())
                            .put("url", sFound == null ? "" : sFound.page())
                            .put("state", checking ? "checking" : failedBefore ? "failed" : sState)
                            .put("error", checking ? "" : failedBefore ? notInstalled : sError)
                            .put("checkError", sCheckError)
                            .put("checked", sChecked)
                            .put("rebootMode", "single")
                            .put("customUrl", OnlineUpdate.feed(RomUpdateService.this));
                    if (sPercent >= 0) status.put("progress", sPercent / 100.0);
                    return status.toString();
                } catch (JSONException e) {
                    throw new IllegalStateException(e);
                }
            }
        }

        @Override
        public boolean check() {
            enforceCaller();
            int feed = startCheck();
            if (feed < 0) return false;
            Context app = getApplicationContext();
            new Thread(() -> look(app, feed), "tsv-update-check").start();
            return true;
        }

        @Override
        public boolean install() {
            enforceCaller();
            OnlineUpdate.Release release;
            synchronized (RomUpdateService.class) {
                if (sFound == null || installing()) return false;
                release = sFound;
                // Now, not when the main thread gets to it: the app asks for the status right after this.
                sState = "downloading";
                sPercent = -1;
                sError = "";
            }
            Context app = getApplicationContext();
            new Handler(Looper.getMainLooper()).post(() -> UpdateActivity.UpdateFragment.install(app, release));
            return true;
        }

        @Override
        public boolean completeReboot() {
            return false;  // Only for devices with two sets of partitions.
        }

        @Override
        public boolean setCustomUrl(String url) {
            enforceCaller();
            long token = Binder.clearCallingIdentity();
            try {
                synchronized (RomUpdateService.class) {
                    if (installing() || !OnlineUpdate.setFeed(RomUpdateService.this, url)) return false;
                    sFeed++;
                    sAsked = false;
                    sFound = null;
                    sChecking = false;
                    sCheckError = "";
                    sCheckErrorUntil = 0;
                    sChecked = 0;
                }
                changed(getApplicationContext());
                return true;
            } finally {
                Binder.restoreCallingIdentity(token);
            }
        }
    };

    /** The official app, the device owner, or the system itself. */
    private void enforceCaller() {
        if (!allowed()) throw new SecurityException("not allowed for uid " + Binder.getCallingUid());
    }

    private boolean allowed() {
        int uid = Binder.getCallingUid();
        if (uid == Process.ROOT_UID || uid == Process.SYSTEM_UID || uid == Process.SHELL_UID) return true;
        long token = Binder.clearCallingIdentity();
        try {
            PackageInfo app = KioskPermissions.installed(this);
            if (app != null && app.applicationInfo.uid == uid && KioskPermissions.isOfficial(this)) return true;
            String[] packages = getPackageManager().getPackagesForUid(uid);
            DevicePolicyManager policy = getSystemService(DevicePolicyManager.class);
            for (String name : packages == null ? new String[0] : packages) {
                if (policy.isDeviceOwnerApp(name)) return true;
            }
        } finally {
            Binder.restoreCallingIdentity(token);
        }
        return false;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }
}
