/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.tsvsettings;

import android.accounts.AccountManager;
import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserManager;
import android.util.Log;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Makes the official Kiosk Satellite app the device owner. After the first setup Android accepts
 * this only from the shell user, so init runs the command (init.tsvsettings.rc).
 */
final class KioskOwner {
    private static final String TAG = "TsvSettings";
    private static final String PROP = "sys.tsv.kiosk_owner";
    private static final long WAIT_MS = 60_000;

    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static volatile int sResult;

    private KioskOwner() {}

    static boolean isOwner(Context context) {
        return context.getSystemService(DevicePolicyManager.class)
                .isDeviceOwnerApp(KioskPermissions.PACKAGE);
    }

    /** Why it is not possible now, as a text for the user, or 0. */
    static int obstacle(Context context) {
        if (context.getSystemService(DevicePolicyManager.class)
                .getDeviceOwnerComponentOnAnyUser() != null) {
            return R.string.kiosk_owner_other;
        }
        if (AccountManager.get(context).getAccounts().length > 0) {
            return R.string.kiosk_owner_accounts;
        }
        if (context.getSystemService(UserManager.class).getUserCount() > 1) {
            return R.string.kiosk_owner_users;
        }
        return 0;
    }

    /** Asks Android, in the background and once at a time. The answer comes in {@link #takeResult}. */
    static void start(Context context) {
        if (RUNNING.compareAndSet(false, true)) {
            new Thread(() -> finish(context), "kiosk-owner").start();
        }
    }

    /** The same, but waits for the end of it: not for the main thread. */
    static void run(Context context) {
        if (RUNNING.compareAndSet(false, true)) finish(context);
    }

    private static void finish(Context context) {
        sResult = 0;
        try {
            sResult = attempt(context);
        } catch (RuntimeException e) {
            // Whoever waits for this still has other things to do.
            Log.e(TAG, "device owner", e);
            sResult = R.string.kiosk_owner_failed;
        } finally {
            RUNNING.set(false);
        }
    }

    /** Also true for a page that did not start it. */
    static boolean running() {
        return RUNNING.get();
    }

    /** Why the last attempt did not work, as a text for the user, or 0. Tells it once. */
    static int takeResult() {
        int result = sResult;
        sResult = 0;
        // Nobody waits any more, but the command has not ended.
        if (SystemProperties.getInt(PROP, 0) == 1) return R.string.kiosk_owner_unknown;
        return result;
    }

    private static int attempt(Context context) {
        if (!KioskPermissions.isOfficial(context)) return R.string.kiosk_app_unofficial;
        SystemProperties.set(PROP, "1");
        // init puts it back to 0 when the command has ended, so only then the answer is final.
        long end = SystemClock.elapsedRealtime() + WAIT_MS;
        while (SystemProperties.getInt(PROP, 0) == 1) {
            if (SystemClock.elapsedRealtime() > end) return R.string.kiosk_owner_unknown;
            SystemClock.sleep(200);
        }
        return isOwner(context) ? 0 : R.string.kiosk_owner_failed;
    }
}
