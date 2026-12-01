/*
 * Copyright (C) 2026 Raimondas Rimkus
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package rkr.simplekeyboard.inputmethod.latin.settings;

import android.content.Intent;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceFragment;

import rkr.simplekeyboard.inputmethod.R;
import rkr.simplekeyboard.inputmethod.latin.clipboard.ClipboardNotesActivity;

public final class ClipboardSettingsFragment extends PreferenceFragment {
    private static final String PREF_MANAGE_NOTES = "clipboard_manage_notes";

    @Override
    public void onCreate(final Bundle icicle) {
        super.onCreate(icicle);
        addPreferencesFromResource(R.xml.prefs_clipboard);

        final Preference manageNotes = findPreference(PREF_MANAGE_NOTES);
        if (manageNotes != null) {
            manageNotes.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(getActivity(), ClipboardNotesActivity.class));
                return true;
            });
        }
    }
}
