package rkr.simplekeyboard.inputmethod.latin.settings;

import android.os.Bundle;
import android.preference.PreferenceFragment;
import rkr.simplekeyboard.inputmethod.R;

public final class ClipboardSettingsFragment extends PreferenceFragment {
    @Override
    public void onCreate(final Bundle icicle) {
        super.onCreate(icicle);
        addPreferencesFromResource(R.xml.prefs_clipboard);
    }
}
