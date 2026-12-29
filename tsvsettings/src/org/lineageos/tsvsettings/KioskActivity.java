/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.tsvsettings;

import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

import java.util.List;

/** Prepares the device for the Kiosk Satellite app, which the user installs. */
public class KioskActivity extends CollapsingToolbarBaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new KioskFragment())
                    .commit();
        }
    }

    public static class KioskFragment extends PreferenceFragmentCompat {
        private Preference mApp;
        private Preference mGrant;
        private boolean mBusy;

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.kiosk, rootKey);
            mApp = findPreference("kiosk_app");
            mGrant = findPreference("kiosk_grant");
            mGrant.setOnPreferenceClickListener(p -> {
                ask();
                return true;
            });
        }

        @Override
        public void onResume() {
            super.onResume();
            // The app can have been installed or removed meanwhile.
            PackageInfo info = KioskPermissions.installed(requireContext());
            boolean official = info != null && KioskPermissions.isOfficial(requireContext());
            mApp.setSummary(info == null ? getString(R.string.kiosk_app_missing)
                    : official ? info.versionName : getString(R.string.kiosk_app_unofficial));
            mGrant.setEnabled(official && !mBusy);
        }

        private void ask() {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.kiosk_grant_ask_title)
                    .setMessage(R.string.kiosk_grant_ask_text)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.kiosk_grant_allow, (d, w) -> grant())
                    .show();
        }

        private void grant() {
            if (mBusy) return;
            mBusy = true;
            mGrant.setEnabled(false);
            mGrant.setSummary(R.string.kiosk_grant_busy);
            Context app = requireContext().getApplicationContext();
            new Thread(() -> {
                List<String> failed = KioskPermissions.grant(app);
                new Handler(Looper.getMainLooper()).post(() -> {
                    mBusy = false;
                    if (!isAdded()) return;
                    mGrant.setEnabled(true);
                    mGrant.setSummary(failed.isEmpty() ? getString(R.string.kiosk_grant_done)
                            : getString(R.string.kiosk_grant_failed, String.join(", ", failed)));
                });
            }, "kiosk-grant").start();
        }
    }
}
