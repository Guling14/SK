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
 * both the settings activity and the keyboard process see the same list. A note is a text note,
 * a photo note (content URI), or both.</p>
 */
public final class ClipboardNoteStore {
    private static final String TAG = ClipboardNoteStore.class.getSimpleName();
    private static final String PREFS_NAME = "clipboard_notes";
    private static final String KEY_NOTES = "notes";
    private static final String KEY_ID = "id";
    private static final String KEY_TEXT = "text";
    private static final String KEY_IMAGE = "image";
    private static final String KEY_X = "x";
    private static final String KEY_Y = "y";

    private static final float GRID_STEP_X = 216f;
    private static final float GRID_STEP_Y = 200f;
    private static final float GRID_ORIGIN = 8f;

    private static ClipboardNoteStore sInstance;

    /** A single saved clipboard note. {@code imageUri} may be {@code null}. */
    public static final class Note {
        public final long id;
        public final String text;
        public final String imageUri;
        /** Position on the spatial clipboard canvas, in dp. */
        public final float x;
        public final float y;

        Note(final long id, final String text, final String imageUri, final float x,
                final float y) {
            this.id = id;
            this.text = text;
            this.imageUri = imageUri;
            this.x = x;
            this.y = y;
        }

        public boolean hasImage() {
            return imageUri != null && !imageUri.isEmpty();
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
                notes.add(new Note(
                        object.optLong(KEY_ID, i + 1),
                        object.optString(KEY_TEXT, ""),
                        object.has(KEY_IMAGE) && !object.isNull(KEY_IMAGE)
                                ? object.optString(KEY_IMAGE, null) : null,
                        (float) object.optDouble(KEY_X, defaultSpot(i)[0]),
                        (float) object.optDouble(KEY_Y, defaultSpot(i)[1])));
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
        final float[] spot = findFreeSpot(notes);
        notes.add(0, new Note(nextId(notes), trimmed, null, spot[0], spot[1]));
        saveNotes(notes);
    }

    public void addImageNote(final String imageUri) {
        if (imageUri == null || imageUri.isEmpty()) {
            return;
        }
        final List<Note> notes = getNotes();
        final float[] spot = findFreeSpot(notes);
        notes.add(0, new Note(nextId(notes), "", imageUri, spot[0], spot[1]));
        saveNotes(notes);
    }

    public void updateNote(final long id, final String text) {
        final List<Note> notes = getNotes();
        for (int i = 0; i < notes.size(); i++) {
            final Note note = notes.get(i);
            if (note.id == id) {
                final String trimmed = sanitize(text);
                if (trimmed.isEmpty() && !note.hasImage()) {
                    return;
                }
                notes.set(i, new Note(id, trimmed, note.imageUri, note.x, note.y));
                saveNotes(notes);
                return;
            }
        }
    }

    /** Remembers where the user dropped a note on the canvas. */
    public void updatePosition(final long id, final float x, final float y) {
        final List<Note> notes = getNotes();
        for (int i = 0; i < notes.size(); i++) {
            final Note note = notes.get(i);
            if (note.id == id) {
                notes.set(i, new Note(id, note.text, note.imageUri, x, y));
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

    /**
     * First grid slot on the canvas that no note occupies yet, in dp. Used for new notes and for
     * the transient system clipboard card.
     */
    public static float[] findFreeSpot(final List<Note> notes) {
        for (int i = 0; i < 400; i++) {
            final float[] spot = defaultSpot(i);
            if (!isOccupied(notes, spot[0], spot[1])) {
                return spot;
            }
        }
        return new float[]{GRID_ORIGIN, GRID_ORIGIN + notes.size() * GRID_STEP_Y};
    }

    private static float[] defaultSpot(final int index) {
        return new float[]{
                GRID_ORIGIN + (index % 2) * GRID_STEP_X,
                GRID_ORIGIN + (index / 2) * GRID_STEP_Y};
    }

    private static boolean isOccupied(final List<Note> notes, final float x, final float y) {
        for (final Note note : notes) {
            if (Math.abs(note.x - x) < ClipboardCanvasView.CARD_WIDTH_DP
                    && Math.abs(note.y - y) < ClipboardCanvasView.CARD_HEIGHT_DP) {
                return true;
            }
        }
        return false;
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
                object.put(KEY_X, note.x);
                object.put(KEY_Y, note.y);
                if (note.hasImage()) {
                    object.put(KEY_IMAGE, note.imageUri);
                }
            } catch (final JSONException e) {
                Log.e(TAG, "Failed to build clipboard note", e);
                continue;
            }
            array.put(object);
        }
        mPrefs.edit().putString(KEY_NOTES, array.toString()).apply();
    }
}
