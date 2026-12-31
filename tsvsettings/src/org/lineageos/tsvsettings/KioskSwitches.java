/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.tsvsettings;

import android.content.Context;
import android.os.SystemProperties;

/**
 * Kiosk Satellite takes care of the screen itself, so with that app the mic-mute button and the
 * camera slider leave the screen alone. Only a switch the user never chose an action for changes,
 * and it goes back once the app is gone.
 */
final class KioskSwitches {
    /** Which switches were changed here: the sum of the bits below. */
    private static final String MARKER = "persist.sys.tsv.kiosk_switches";
    private static final String NOTHING = "none";
    private static final String[] PROPS = {ButtonsActivity.PROP_MUTE, ButtonsActivity.PROP_SLIDER};

    /** The open buttons page, told after every change here. */
    private static Runnable sPage;

    private KioskSwitches() {}

    static synchronized void leaveScreenOn(Context context) {
        int changed = 0;
        boolean[] free = new boolean[PROPS.length];
        for (int i = 0; i < PROPS.length; i++) {
            // Empty: never chosen. The page writes every choice, also that of the default action.
            free[i] = SystemProperties.get(PROPS[i]).isEmpty();
            if (free[i] || changedHere(PROPS[i])) changed |= 1 << i;
        }
        // First the marker, in the same store: also a power cut leaves nothing that stays behind.
        mark(changed);
        for (int i = 0; i < PROPS.length; i++) {
            if (free[i]) SystemProperties.set(PROPS[i], NOTHING);
        }
        // The app can have been removed meanwhile.
        undoWithoutApp(context);
        tellPage();
    }

    /** The user chose an action, so from now on it is theirs. */
    static synchronized void choose(String prop, String action) {
        SystemProperties.set(prop, action);
        int changed = marker();
        for (int i = 0; i < PROPS.length; i++) {
            if (PROPS[i].equals(prop)) changed &= ~(1 << i);
        }
        if (changed != marker()) mark(changed);
    }

    /** Puts back what was changed here, once the app is gone for every user. */
    static synchronized void undoWithoutApp(Context context) {
        if (marker() == 0 || KioskPermissions.presentForAnyUser(context)) return;
        for (String prop : PROPS) {
            if (changedHere(prop)) SystemProperties.set(prop, "");
        }
        mark(0);
        tellPage();
    }

    /** Whether this switch does nothing because of this class; adb can have written another value. */
    static boolean changedHere(String prop) {
        for (int i = 0; i < PROPS.length; i++) {
            if (PROPS[i].equals(prop)) {
                return (marker() & 1 << i) != 0 && NOTHING.equals(SystemProperties.get(prop));
            }
        }
        return false;
    }

    static synchronized void setPage(Runnable page) {
        sPage = page;
    }

    private static void tellPage() {
        if (sPage != null) sPage.run();
    }

    private static int marker() {
        return SystemProperties.getInt(MARKER, 0);
    }

    private static void mark(int changed) {
        SystemProperties.set(MARKER, changed == 0 ? "" : Integer.toString(changed));
    }
}
