/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.tsvsettings;

import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.preference.PreferenceFragmentCompat;

/** A page with work that a rotation must not lose: it stays, and only its views and its activity are made again. */
public abstract class KeptPage extends PreferenceFragmentCompat {
    protected boolean mBusy;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setRetainInstance(true);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        // The rows need the preference theme. PreferenceFragmentCompat puts it on the activity in onCreate(), which does
        // not run again for the next activity of a page that stays.
        TypedValue theme = new TypedValue();
        requireContext().getTheme().resolveAttribute(androidx.preference.R.attr.preferenceTheme, theme, true);
        requireContext().getTheme().applyStyle(theme.resourceId != 0 ? theme.resourceId
                : androidx.preference.R.style.PreferenceThemeOverlay, false);
        return super.onCreateView(inflater, container, savedInstanceState);
    }

    @Override
    public void onStart() {
        super.onStart();
        keepScreenOn();
    }

    /** As long as the page is busy. */
    protected void keepScreenOn() {
        if (getActivity() == null) return;
        if (mBusy) getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
}
