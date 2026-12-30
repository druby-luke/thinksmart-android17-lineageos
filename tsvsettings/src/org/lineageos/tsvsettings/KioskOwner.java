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

/**
 * Makes the official Kiosk Satellite app the device owner. After the first setup Android accepts
 * this only from the shell user, so init runs the command (init.tsvsettings.rc).
 */
final class KioskOwner {
    private static final String PROP = "sys.tsv.kiosk_owner";
    private static final long WAIT_MS = 30_000;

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

    /** Takes seconds: not for the main thread. */
    static boolean set(Context context) {
        if (!KioskPermissions.isOfficial(context)) return false;
        SystemProperties.set(PROP, "0");
        SystemProperties.set(PROP, "1");
        long end = SystemClock.elapsedRealtime() + WAIT_MS;
        while (!isOwner(context) && SystemClock.elapsedRealtime() < end) SystemClock.sleep(500);
        SystemProperties.set(PROP, "0");
        return isOwner(context);
    }
}
