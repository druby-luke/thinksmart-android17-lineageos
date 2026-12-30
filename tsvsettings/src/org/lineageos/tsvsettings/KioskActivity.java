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
import android.view.WindowManager;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

import java.util.List;

/** Installs the Kiosk Satellite app of its maker and gives it its permissions, both on request. */
public class KioskActivity extends CollapsingToolbarBaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // As Android does on its own pages for this: no other app may cover the questions.
        getWindow().setHideOverlayWindows(true);
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new KioskFragment())
                    .commit();
        }
    }

    public static class KioskFragment extends PreferenceFragmentCompat {
        private Preference mApp;
        private Preference mInstall;
        private Preference mGrant;
        private Preference mOwner;
        private boolean mBusy;
        private boolean mFollowing;
        private final Handler mHandler = new Handler(Looper.getMainLooper());
        private final Runnable mFollowOwner = this::followOwner;

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            // A rotation must not lose a download that runs.
            setRetainInstance(true);
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.kiosk, rootKey);
            mApp = findPreference("kiosk_app");
            mInstall = findPreference("kiosk_install");
            mInstall.setOnPreferenceClickListener(p -> {
                askInstall();
                return true;
            });
            mOwner = findPreference("kiosk_owner");
            mOwner.setOnPreferenceClickListener(p -> {
                askOwner();
                return true;
            });
            mGrant = findPreference("kiosk_grant");
            mGrant.setOnPreferenceClickListener(p -> {
                ask();
                return true;
            });
        }

        @Override
        public void onResume() {
            super.onResume();
            KioskInstaller.cleanUp(requireContext());
            followOwner();
            if (!mBusy && (mFollowing || KioskInstaller.running())) follow();
        }

        /** An install that another copy of this page started. */
        private void follow() {
            if (!isResumed()) return;
            refresh();
            if (!KioskInstaller.running()) {
                mFollowing = false;
                int failure = KioskInstaller.failure();
                mInstall.setSummary(failure != 0 ? failure : R.string.kiosk_install_summary);
                return;
            }
            mFollowing = true;
            mInstall.setSummary(R.string.kiosk_grant_busy);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (isAdded()) follow();
            }, 1000);
        }

        private void refresh() {
            // The app can have been installed or removed meanwhile.
            PackageInfo info = KioskPermissions.installed(requireContext());
            boolean official = info != null && KioskPermissions.isOfficial(requireContext());
            mApp.setSummary(info == null ? getString(R.string.kiosk_app_missing)
                    : official ? info.versionName : getString(R.string.kiosk_app_unofficial));
            // Later versions are up to the app, which updates itself.
            boolean busy = busy();
            mInstall.setVisible(info == null || busy);
            mInstall.setEnabled(!busy);
            mGrant.setEnabled(official && !busy);
            boolean owner = official && KioskOwner.isOwner(requireContext());
            mOwner.setEnabled(official && !owner && !busy);
            if (owner) mOwner.setSummary(R.string.kiosk_owner_done);
        }

        private void askOwner() {
            if (KioskOwner.isOwner(requireContext())) {
                refresh();
                return;
            }
            int obstacle = KioskOwner.obstacle(requireContext());
            if (obstacle != 0) {
                mOwner.setSummary(obstacle);
                return;
            }
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.kiosk_owner_ask_title)
                    .setMessage(R.string.kiosk_owner_ask_text)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.kiosk_owner_confirm, (d, w) -> makeOwner())
                    .show();
        }

        private void makeOwner() {
            if (busy()) return;
            KioskOwner.start(requireContext().getApplicationContext());
            followOwner();
        }

        /** Shows how far it is, also when another copy of this page started it. */
        private void followOwner() {
            mHandler.removeCallbacks(mFollowOwner);
            if (!isResumed()) return;
            // Read before the page is drawn: what ends meanwhile gets one more look.
            boolean owning = KioskOwner.running();
            boolean again = owning || KioskPermissions.granting();
            refresh();
            if (owning) {
                mOwner.setSummary(R.string.kiosk_grant_busy);
            } else if (!KioskOwner.isOwner(requireContext())) {
                int failure = KioskOwner.takeResult();
                mOwner.setSummary(failure != 0 ? failure : R.string.kiosk_owner_summary);
            }
            if (again) mHandler.postDelayed(mFollowOwner, 500);
        }

        /** Also when another copy of this page started it. */
        private boolean busy() {
            return mBusy || KioskInstaller.running() || KioskOwner.running()
                    || KioskPermissions.granting();
        }

        private void busy(boolean on) {
            mBusy = on;
            refresh();
            if (getActivity() == null) return;
            if (on) getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        /** Runs on the main thread, when the page is still there. */
        private void ui(Runnable r) {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (isAdded()) r.run();
            });
        }

        private void askInstall() {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.kiosk_install_ask_title)
                    .setMessage(R.string.kiosk_install_ask_text)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.kiosk_install_yes, (d, w) -> install())
                    .show();
        }

        private void install() {
            if (mBusy) return;
            busy(true);
            mInstall.setSummary(R.string.kiosk_grant_busy);
            Context app = requireContext().getApplicationContext();
            new Thread(() -> {
                try {
                    KioskInstaller.run(app, percent -> ui(() -> mInstall.setSummary(percent < 100
                            ? getString(R.string.kiosk_install_progress, percent)
                            : getString(R.string.kiosk_install_installing))));
                    ui(() -> {
                        busy(false);
                        ask();
                    });
                } catch (KioskInstaller.Failed e) {
                    ui(() -> {
                        busy(false);
                        mInstall.setSummary(e.text);
                    });
                }
            }, "kiosk-install").start();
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
            if (busy()) return;
            busy(true);
            mGrant.setSummary(R.string.kiosk_grant_busy);
            Context app = requireContext().getApplicationContext();
            new Thread(() -> {
                List<String> failed = KioskPermissions.grant(app);
                ui(() -> {
                    busy(false);
                    mGrant.setSummary(failed.isEmpty() ? getString(R.string.kiosk_grant_done)
                            : getString(R.string.kiosk_grant_failed, String.join(", ", failed)));
                });
            }, "kiosk-grant").start();
        }
    }
}
