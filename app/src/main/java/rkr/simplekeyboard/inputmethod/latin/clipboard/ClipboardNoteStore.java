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

package rkr.simplekeyboard.inputmethod.latin.clipboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Stores the user's clipboard notes, shared between the settings app and the IME.
 *
 * <p>The data lives in a private {@link SharedPreferences} file as a small JSON array so that
 * both the settings activity and the keyboard process see the same list.</p>
 */
public final class ClipboardNoteStore {
    private static final String TAG = ClipboardNoteStore.class.getSimpleName();
    private static final String PREFS_NAME = "clipboard_notes";
    private static final String KEY_NOTES = "notes";
    private static final String KEY_ID = "id";
    private static final String KEY_TEXT = "text";

    private static ClipboardNoteStore sInstance;

    /** A single saved clipboard note. */
    public static final class Note {
        public final long id;
        public final String text;

        Note(final long id, final String text) {
            this.id = id;
            this.text = text;
        }
    }

    private final SharedPreferences mPrefs;

    private ClipboardNoteStore(final Context context) {
        mPrefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static synchronized ClipboardNoteStore getInstance(final Context context) {
        if (sInstance == null) {
            sInstance = new ClipboardNoteStore(context);
        }
        return sInstance;
    }

    /** Returns the saved notes, newest first. */
    public List<Note> getNotes() {
        final List<Note> notes = new ArrayList<>();
        final String raw = mPrefs.getString(KEY_NOTES, null);
        if (raw == null) {
            return notes;
        }
        try {
            final JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                final JSONObject object = array.getJSONObject(i);
                notes.add(new Note(object.optLong(KEY_ID, i + 1), object.optString(KEY_TEXT, "")));
            }
        } catch (final JSONException e) {
            Log.e(TAG, "Failed to read clipboard notes", e);
        }
        return notes;
    }

    public void addNote(final String text) {
        final String trimmed = sanitize(text);
        if (trimmed.isEmpty()) {
            return;
        }
        final List<Note> notes = getNotes();
        notes.add(0, new Note(nextId(notes), trimmed));
        saveNotes(notes);
    }

    public void updateNote(final long id, final String text) {
        final String trimmed = sanitize(text);
        if (trimmed.isEmpty()) {
            return;
        }
        final List<Note> notes = getNotes();
        for (int i = 0; i < notes.size(); i++) {
            if (notes.get(i).id == id) {
                notes.set(i, new Note(id, trimmed));
                saveNotes(notes);
                return;
            }
        }
    }

    public void deleteNote(final long id) {
        final List<Note> notes = getNotes();
        for (int i = 0; i < notes.size(); i++) {
            if (notes.get(i).id == id) {
                notes.remove(i);
                saveNotes(notes);
                return;
            }
        }
    }

    private static long nextId(final List<Note> notes) {
        long max = 0;
        for (final Note note : notes) {
            max = Math.max(max, note.id);
        }
        return max + 1;
    }

    private static String sanitize(final String text) {
        return text == null ? "" : text.trim();
    }

    private void saveNotes(final List<Note> notes) {
        final JSONArray array = new JSONArray();
        for (final Note note : notes) {
            final JSONObject object = new JSONObject();
            try {
                object.put(KEY_ID, note.id);
                object.put(KEY_TEXT, note.text);
            } catch (final JSONException e) {
                Log.e(TAG, "Failed to build clipboard note", e);
                continue;
            }
            array.put(object);
        }
        mPrefs.edit().putString(KEY_NOTES, array.toString()).apply();
    }
}
