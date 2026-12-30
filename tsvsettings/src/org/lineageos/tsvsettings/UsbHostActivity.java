/*
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.tsvsettings;

import android.os.Bundle;
import android.os.SystemProperties;

import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.TwoStatePreference;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

/** USB host mode switch: vendor init changes the role of the USB port when the property changes. */
public class UsbHostActivity extends CollapsingToolbarBaseActivity {

    static final String PROP_USB_HOST = "persist.sys.tsv.usb_host";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new UsbHostFragment())
                    .commit();
        }
    }

    public static class UsbHostFragment extends PreferenceFragmentCompat {
        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.usb_host, rootKey);
            TwoStatePreference sw = findPreference("usb_host");
            if (sw == null) return;
            sw.setChecked(SystemProperties.getBoolean(PROP_USB_HOST, false));
            sw.setOnPreferenceChangeListener((p, value) -> {
                SystemProperties.set(PROP_USB_HOST, (Boolean) value ? "1" : "0");
                return true;
            });
        }
    }
}
