/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.tsvsettings;

import android.app.AppOpsManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.PowerExemptionManager;
import android.os.UserHandle;
import android.provider.DeviceConfig;
import android.provider.Settings;
import android.util.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Gives the official Kiosk Satellite app everything it asks for, after the user has agreed.
 * Android itself keeps this over updates of the app and restarts, so nothing runs afterwards and
 * what the user takes away later stays away. The exception is Wi-Fi, see checkWifi.
 */
final class KioskPermissions {
    private static final String TAG = "TsvSettings";
    static final String PACKAGE = "me.jxl.kiosk_satellite";
    /** SHA-256 of the certificate of the official releases. */
    static final String CERTIFICATE =
            "2a77134ce11f65ba9d08bed669fdcb742a25633c5665a6135aeca30040b068fc";

    private static final String[] RUNTIME = {
        android.Manifest.permission.RECORD_AUDIO,
        android.Manifest.permission.CAMERA,
        android.Manifest.permission.ACCESS_COARSE_LOCATION,
        android.Manifest.permission.ACCESS_FINE_LOCATION,
        android.Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        android.Manifest.permission.BLUETOOTH_SCAN,
        android.Manifest.permission.BLUETOOTH_CONNECT,
        android.Manifest.permission.POST_NOTIFICATIONS,
        android.Manifest.permission.READ_MEDIA_IMAGES,
        android.Manifest.permission.READ_MEDIA_VIDEO,
    };

    private static final String[] APP_OPS = {
        AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
        AppOpsManager.OPSTR_WRITE_SETTINGS,
        AppOpsManager.OPSTR_GET_USAGE_STATS,
        AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES,
        AppOpsManager.OPSTR_MANAGE_EXTERNAL_STORAGE,
    };

    private interface Step {
        void run() throws Exception;
    }

    private static final String WIFI = "wifi";
    private static final String WIFI_LOCK_IGNORED = "high_perf_lock_deprecated";
    private static final String WIFI_MARKER = "tsv_kiosk_wifi_lock_allowed";

    private static volatile boolean sGranting;

    private KioskPermissions() {}

    /** The installed app, or null. */
    static PackageInfo installed(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(PACKAGE,
                    PackageManager.GET_PERMISSIONS);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** Another app can use the same package name; only the certificate proves which one it is. */
    static boolean isOfficial(Context context) {
        byte[] digest = new byte[CERTIFICATE.length() / 2];
        for (int i = 0; i < digest.length; i++) {
            digest[i] = (byte) Integer.parseInt(CERTIFICATE.substring(2 * i, 2 * i + 2), 16);
        }
        return context.getPackageManager().hasSigningCertificate(PACKAGE, digest,
                PackageManager.CERT_INPUT_SHA256);
    }

    /**
     * The one setting that counts for the whole device: put it back if Android lost it, and undo it
     * once the app is gone. Does nothing until somebody allowed it here.
     */
    static void checkWifi(Context context) {
        ContentResolver cr = context.getContentResolver();
        if (!UserHandle.of(UserHandle.myUserId()).isSystem()
                || Settings.Global.getInt(cr, WIFI_MARKER, 0) != 1) {
            return;
        }
        if (presentForAnyUser(context)) {
            DeviceConfig.setProperty(WIFI, WIFI_LOCK_IGNORED, "false", false);
        } else {
            DeviceConfig.deleteProperty(WIFI, WIFI_LOCK_IGNORED);
            // Otherwise again at the next start.
            if (DeviceConfig.getString(WIFI, WIFI_LOCK_IGNORED, null) == null) {
                Settings.Global.putInt(cr, WIFI_MARKER, 0);
            }
        }
    }

    /** The app of any user counts for a setting that is the same for the whole device. */
    static boolean presentForAnyUser(Context context) {
        try {
            context.getPackageManager().getPackageInfo(PACKAGE, PackageManager.MATCH_ANY_USER);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Also true for a page that did not start it. */
    static boolean granting() {
        return sGranting;
    }

    /**
     * Grants everything. Returns what failed; empty means all is well. With owner the app also
     * becomes the device owner, at the moment that fits; {@link KioskOwner#takeResult} tells how
     * that went.
     */
    static List<String> grant(Context context, boolean owner) {
        sGranting = true;
        try {
            return grantAll(context, owner);
        } finally {
            sGranting = false;
        }
    }

    private static List<String> grantAll(Context context, boolean owner) {
        List<String> failed = new ArrayList<>();
        PackageInfo info = installed(context);
        if (info == null || !isOfficial(context)) {
            failed.add(PACKAGE);
            return failed;
        }
        PackageManager pm = context.getPackageManager();
        int uid = info.applicationInfo.uid;
        List<String> requested = info.requestedPermissions == null
                ? List.of() : Arrays.asList(info.requestedPermissions);

        for (String permission : RUNTIME) {
            if (!requested.contains(permission)) continue;
            attempt(failed, permission, () -> pm.grantRuntimePermission(PACKAGE, permission,
                    UserHandle.getUserHandleForUid(uid)));
        }

        attempt(failed, "location", () -> context.getSystemService(LocationManager.class)
                .setLocationEnabledForUser(true, UserHandle.getUserHandleForUid(uid)));

        AppOpsManager ops = context.getSystemService(AppOpsManager.class);
        for (String op : APP_OPS) {
            attempt(failed, op, () -> {
                // Setting some of these stops the app, also when nothing changes.
                if (ops.unsafeCheckOpNoThrow(op, uid, PACKAGE) == AppOpsManager.MODE_ALLOWED) {
                    return;
                }
                if (AppOpsManager.OPSTR_MANAGE_EXTERNAL_STORAGE.equals(op)) {
                    ops.setUidMode(op, uid, AppOpsManager.MODE_ALLOWED);
                } else {
                    ops.setMode(op, uid, PACKAGE, AppOpsManager.MODE_ALLOWED);
                }
            });
        }

        attempt(failed, "battery", () -> context.getSystemService(PowerExemptionManager.class)
                .addToPermanentAllowList(PACKAGE));

        // The app holds a Wi-Fi lock while the screen is off. Android 14 and later ignore that lock
        // then, unless this is false: the radio sleeps and answers come 0.2 seconds later. It counts
        // for a lock taken from now on, so an app that runs already needs a restart of the device.
        attempt(failed, "Wi-Fi", () -> {
            if (!DeviceConfig.setProperty(WIFI, WIFI_LOCK_IGNORED, "false", false)) {
                throw new IllegalStateException("not written");
            }
            Settings.Global.putInt(context.getContentResolver(), WIFI_MARKER, 1);
        });

        attempt(failed, "buttons", () -> KioskSwitches.leaveScreenOn(context));

        // From here on every step starts the app, which looks at its permissions and at the owner at
        // that moment. The owner comes first, so that also the very first start has everything.
        if (owner) KioskOwner.run(context);
        attempt(failed, "notifications", () -> context.getSystemService(NotificationManager.class)
                .setNotificationListenerAccessGranted(
                        service(pm, ".MediaSessionListener"), true));
        attempt(failed, "accessibility", () -> enableAccessibility(context,
                service(pm, ".KioskAccessibilityService")));
        return failed;
    }

    /** Android accepts a name that does not exist; the user would then read that all is well. */
    private static ComponentName service(PackageManager pm, String name)
            throws PackageManager.NameNotFoundException {
        ComponentName service = new ComponentName(PACKAGE, PACKAGE + name);
        pm.getServiceInfo(service, PackageManager.MATCH_DISABLED_COMPONENTS);
        return service;
    }

    private static void enableAccessibility(Context context, ComponentName service) {
        ContentResolver cr = context.getContentResolver();
        String now = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        boolean present = false;
        if (now != null) {
            for (String name : now.split(":")) {
                present |= service.equals(ComponentName.unflattenFromString(name));
            }
        }
        if (!present) {
            String name = service.flattenToString();
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    now == null || now.isEmpty() ? name : now + ":" + name);
        }
        Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
    }

    private static void attempt(List<String> failed, String name, Step step) {
        try {
            step.run();
        } catch (Exception e) {
            Log.w(TAG, "Kiosk Satellite: " + name + " not granted", e);
            failed.add(name);
        }
    }
}
