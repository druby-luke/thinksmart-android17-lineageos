/*
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.tsvsettings;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

import java.util.ArrayList;
import java.util.List;

/** Lets the user choose what the mic-mute button and privacy slider do (read by vendor tsv-buttons). */
public class ButtonsActivity extends CollapsingToolbarBaseActivity {

    static final String PROP_MUTE = "persist.sys.tsv.mute_action";
    static final String PROP_SLIDER = "persist.sys.tsv.slider_action";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // SettingsLib base activity: Settings look, collapsing toolbar, edge-to-edge insets handled.
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new ButtonsFragment())
                    .commit();
        }
    }

    public static class ButtonsFragment extends PreferenceFragmentCompat {
        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.buttons, rootKey);
            bind("mute_action", PROP_MUTE);
            bind("slider_action", PROP_SLIDER);
        }

        @Override
        public void onResume() {
            super.onResume();
            // Kiosk Satellite can be set up or removed meanwhile, also while this page is open.
            Handler main = new Handler(Looper.getMainLooper());
            KioskSwitches.setPage(() -> main.post(this::refresh));
            refresh();
        }

        @Override
        public void onPause() {
            KioskSwitches.setPage(null);
            super.onPause();
        }

        private void refresh() {
            if (!isAdded()) return;
            show("mute_action", PROP_MUTE);
            show("slider_action", PROP_SLIDER);
            showNote();
        }

        private void showNote() {
            List<String> names = new ArrayList<>();
            if (KioskSwitches.changedHere(PROP_MUTE)) names.add(getString(R.string.mute_title));
            if (KioskSwitches.changedHere(PROP_SLIDER)) names.add(getString(R.string.slider_title));
            Preference note = findPreference("kiosk_note");
            note.setVisible(!names.isEmpty());
            note.setSummary(getString(R.string.buttons_kiosk_summary, String.join(", ", names)));
        }

        private void show(String key, String prop) {
            ListPreference pref = findPreference(key);
            // Empty after it was put back: the default action.
            pref.setValue(SystemProperties.get(prop, "power"));
        }

        private void bind(String key, String prop) {
            ListPreference pref = findPreference(key);
            if (pref == null) return;
            pref.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            pref.setOnPreferenceChangeListener((p, value) -> {
                KioskSwitches.choose(prop, (String) value);
                showNote();
                return true;
            });
        }
    }
}
