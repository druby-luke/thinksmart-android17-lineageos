/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.tsvsettings;

import android.content.ContentResolver;
import android.content.Context;
import android.os.SystemProperties;
import android.provider.Settings;

/**
 * Kiosk Satellite takes care of the screen itself, so with that app the mic-mute button and the
 * camera slider leave the screen alone. Only a switch the user never chose an action for changes,
 * and it goes back once the app is gone.
 */
final class KioskSwitches {
    /** Which switches were changed here: the sum of the bits below. */
    private static final String MARKER = "tsv_kiosk_switches";
    private static final String NOTHING = "none";
    private static final String[] PROPS = {ButtonsActivity.PROP_MUTE, ButtonsActivity.PROP_SLIDER};

    private KioskSwitches() {}

    static void leaveScreenOn(Context context) {
        int changed = 0;
        boolean[] free = new boolean[PROPS.length];
        for (int i = 0; i < PROPS.length; i++) {
            String now = SystemProperties.get(PROPS[i]);
            // Empty: never chosen. The page writes every choice, also that of the default action.
            free[i] = now.isEmpty();
            if (free[i] || NOTHING.equals(now) && (changed(context) & 1 << i) != 0) {
                changed |= 1 << i;
            }
        }
        // First the marker: an interruption then leaves nothing that cannot be undone.
        Settings.Global.putInt(context.getContentResolver(), MARKER, changed);
        for (int i = 0; i < PROPS.length; i++) {
            if (free[i]) SystemProperties.set(PROPS[i], NOTHING);
        }
    }

    /** The user chose an action, so from now on it is theirs. */
    static void chosen(Context context, String prop) {
        int changed = changed(context);
        for (int i = 0; i < PROPS.length; i++) {
            if (PROPS[i].equals(prop)) changed &= ~(1 << i);
        }
        Settings.Global.putInt(context.getContentResolver(), MARKER, changed);
    }

    /** Puts back what was changed here, once the app is gone for every user. */
    static void undoWithoutApp(Context context) {
        int changed = changed(context);
        if (changed == 0 || KioskPermissions.presentForAnyUser(context)) return;
        for (int i = 0; i < PROPS.length; i++) {
            // Something else, for example adb, can have written it meanwhile.
            if ((changed & 1 << i) != 0 && NOTHING.equals(SystemProperties.get(PROPS[i]))) {
                SystemProperties.set(PROPS[i], "");
            }
        }
        Settings.Global.putInt(context.getContentResolver(), MARKER, 0);
    }

    static int changed(Context context) {
        ContentResolver cr = context.getContentResolver();
        return Settings.Global.getInt(cr, MARKER, 0);
    }
}
