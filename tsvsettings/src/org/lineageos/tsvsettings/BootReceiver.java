/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.tsvsettings;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PersistableBundle;
import android.os.SystemUpdateManager;
import android.provider.Settings;
import android.util.Log;

/**
 * Once per device: turn on Accessibility > Color and motion > Remove animations (window,
 * transition and animator duration scale 0). Animations cost a lot of CPU and GPU time on this
 * hardware. Applied once, also on devices updated from an older build; turning animations back on
 * in Settings is kept, because the marker stops it from running again.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "TsvSettings";
    private static final String MARKER = "tsv_remove_animations_default_applied";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_PACKAGE_FULLY_REMOVED.equals(intent.getAction())) {
            KioskSwitches.undoWithoutApp(context);
            return;
        }
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        // Not when somebody was so quick that an update runs already.
        if (!UpdateActivity.installing()) {
            UpdateActivity.deleteCopy();
            UpdateActivity.reportResult(context);
            if (UpdateActivity.failedText(context) != null) RomUpdateService.changed(context);
        }
        KioskInstaller.cleanUp(context);
        KioskPermissions.checkWifi(context);
        KioskSwitches.undoWithoutApp(context);
        showVersion(context);
        ContentResolver cr = context.getContentResolver();
        if (Settings.Global.getInt(cr, MARKER, 0) == 1) return;
        Settings.Global.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, 0f);
        Settings.Global.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 0f);
        Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        Settings.Global.putInt(cr, MARKER, 1);
        Log.i(TAG, "Remove animations turned on (first boot default)");
    }

    /** The summary of the "System updates" row in Settings: "Updated to Android 17, Agile Alpaca 5". */
    private static void showVersion(Context context) {
        PersistableBundle info = new PersistableBundle();
        info.putInt(SystemUpdateManager.KEY_STATUS, SystemUpdateManager.STATUS_IDLE);
        info.putString(SystemUpdateManager.KEY_TITLE, Build.VERSION.RELEASE_OR_PREVIEW_DISPLAY + ", "
                + UpdateActivity.name(Build.VERSION.INCREMENTAL));
        context.getSystemService(SystemUpdateManager.class).updateSystemUpdateInfo(info);
    }
}
