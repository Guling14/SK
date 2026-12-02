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
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.UserManager;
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
    private static final String KEY_FORMAT = "format";
    private static final String KEY_TITLE = "title";
    private static final String KEY_CREATED_AT = "createdAt";
    private static final String KEY_UPDATED_AT = "updatedAt";
    private static final String KEY_LAST_PAGE = "lastPage";

    /** Note format: plain text (default). */
    public static final String FORMAT_PLAIN = "plain";
    /** Note format: Markdown. */
    public static final String FORMAT_MARKDOWN = "markdown";
    /** Note format: LaTeX math. */
    public static final String FORMAT_LATEX = "latex";
    /** Note format: hand-drawn image. */
    public static final String FORMAT_DRAWING = "drawing";
    /** Note format: PDF document. */
    public static final String FORMAT_PDF = "pdf";

    private static ClipboardNoteStore sInstance;

    /** A single saved clipboard note. {@code imageUri} may be {@code null}. */
    public static final class Note {
        public final long id;
        public final String text;
        public final String imageUri;
        public final String format;
        public final String title;
        public final long createdAt;
        public final long updatedAt;
        public final int lastPage;

        Note(final long id, final String text, final String imageUri,
                final String format, final String title, final long createdAt, final long updatedAt) {
            this(id, text, imageUri, format, title, createdAt, updatedAt, 0);
        }

        Note(final long id, final String text, final String imageUri,
                final String format, final String title, final long createdAt, final long updatedAt,
                final int lastPage) {
            this.id = id;
            this.text = text;
            this.imageUri = imageUri;
            this.format = format;
            this.title = title;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
            this.lastPage = lastPage;
        }

        /** @deprecated Use the full constructor. Kept for backward compatibility during migration. */
        @Deprecated
        Note(final long id, final String text, final String imageUri) {
            this(id, text, imageUri, FORMAT_PLAIN, null, 0, 0);
        }

        public boolean hasImage() {
            return imageUri != null && !imageUri.isEmpty();
        }

        public boolean isPlain() {
            return FORMAT_PLAIN.equals(format);
        }

        public boolean isMarkdown() {
            return FORMAT_MARKDOWN.equals(format);
        }

        public boolean isLatex() {
            return FORMAT_LATEX.equals(format);
        }

        public boolean isDrawing() {
            return FORMAT_DRAWING.equals(format);
        }

        public boolean isPdf() {
            return FORMAT_PDF.equals(format);
        }

        public String getDisplayTitle() {
            final String trimmedTitle = title == null ? "" : title.trim();
            if (!trimmedTitle.isEmpty()) {
                return trimmedTitle;
            }
            if (text != null && !text.isEmpty()) {
                String t = text.trim().replaceAll("\\s+", " ");
                return t.length() > 30 ? t.substring(0, 30) + "..." : t;
            }
            if (isPdf()) {
                return "PDF";
            }
            if (hasImage()) {
                return "Gambar";
            }
            return "Catatan kosong";
        }
    }

    private final Context mContext;
    private SharedPreferences mPrefs;

    private ClipboardNoteStore(final Context context) {
        mContext = context.getApplicationContext();
    }

    public static synchronized ClipboardNoteStore getInstance(final Context context) {
        if (sInstance == null) {
            sInstance = new ClipboardNoteStore(context);
        }
        return sInstance;
    }

    /**
     * Returns the preferences file, or {@code null} while the device is still locked after boot.
     *
     * <p>The keyboard is direct-boot aware but the notes live in credential-protected storage,
     * which cannot be opened until the user unlocks the device for the first time.</p>
     */
    private synchronized SharedPreferences prefs() {
        if (mPrefs != null) {
            return mPrefs;
        }
        final UserManager userManager = (UserManager) mContext.getSystemService(Context.USER_SERVICE);
        if (userManager != null && !userManager.isUserUnlocked()) {
            return null;
        }
        try {
            mPrefs = mContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        } catch (final IllegalStateException e) {
            Log.w(TAG, "Clipboard notes are not available yet", e);
        }
        return mPrefs;
    }

    /** Returns the saved notes, newest first. */
    public synchronized List<Note> getNotes() {
        final List<Note> notes = new ArrayList<>();
        final SharedPreferences prefs = prefs();
        final String raw = prefs == null ? null : prefs.getString(KEY_NOTES, null);
        if (raw == null) {
            return notes;
        }
        try {
            final JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                final JSONObject object = array.getJSONObject(i);
                final long id = object.optLong(KEY_ID, i + 1);
                final String text = object.optString(KEY_TEXT, "");
                final String imageUri = object.has(KEY_IMAGE) && !object.isNull(KEY_IMAGE)
                        ? object.optString(KEY_IMAGE, null) : null;
                final String format = object.optString(KEY_FORMAT, FORMAT_PLAIN);
                final String title = object.optString(KEY_TITLE, null);
                final long createdAt = object.optLong(KEY_CREATED_AT, id); // fallback to id for old notes
                final long updatedAt = object.optLong(KEY_UPDATED_AT, createdAt);
                final int lastPage = object.optInt(KEY_LAST_PAGE, 0);
                notes.add(new Note(id, text, imageUri, format, title, createdAt, updatedAt, lastPage));
            }
        } catch (final JSONException e) {
            Log.e(TAG, "Failed to read clipboard notes", e);
        }
        return notes;
    }

    public void addNote(final String text) {
        addNote(text, FORMAT_PLAIN, null);
    }

    public void addNote(final String text, final String format) {
        addNote(text, format, null);
    }

    public synchronized void addNote(final String text, final String format, final String title) {
        final String trimmed = sanitize(text);
        if (trimmed.isEmpty()) {
            return;
        }
        final List<Note> notes = getNotes();
        final long now = System.currentTimeMillis();
        notes.add(0, new Note(nextId(notes), trimmed, null, format, title, now, now));
        saveNotes(notes);
    }

    public void addImageNote(final String imageUri) {
        addImageNote(imageUri, FORMAT_PLAIN, null);
    }

    public void addImageNote(final String imageUri, final String format) {
        addImageNote(imageUri, format, null);
    }

    public synchronized void addImageNote(final String imageUri, final String format, final String title) {
        if (imageUri == null || imageUri.isEmpty()) {
            return;
        }
        final List<Note> notes = getNotes();
        final long now = System.currentTimeMillis();
        notes.add(0, new Note(nextId(notes), "", imageUri, format, title, now, now));
        saveNotes(notes);
    }

    public void updateNote(final long id, final String text) {
        updateNote(id, text, null, null);
    }

    public void updateNote(final long id, final String text, final String format) {
        updateNote(id, text, format, null);
    }

    public synchronized void updateNote(final long id, final String text, final String format, final String title) {
        final List<Note> notes = getNotes();
        for (int i = 0; i < notes.size(); i++) {
            final Note note = notes.get(i);
            if (note.id == id) {
                final String trimmed = sanitize(text);
                if (trimmed.isEmpty() && !note.hasImage()) {
                    return;
                }
                final String newFormat = format != null ? format : note.format;
                final String newTitle = title != null ? title : note.title;
                final long now = System.currentTimeMillis();
                notes.set(i, new Note(id, trimmed, note.imageUri, newFormat, newTitle, note.createdAt, now));
                saveNotes(notes);
                return;
            }
        }
    }

    public synchronized void deleteNote(final long id) {
        final List<Note> notes = getNotes();
        for (int i = 0; i < notes.size(); i++) {
            if (notes.get(i).id == id) {
                final Note removed = notes.remove(i);
                saveNotes(notes);
                releaseImagePermissionIfUnused(removed, notes);
                return;
            }
        }
    }

    /**
     * Gives back the persisted read permission of a deleted photo note. The system only allows a
     * limited number of persisted URI grants per app, so unused ones must not pile up.
     */
    private void releaseImagePermissionIfUnused(final Note removed, final List<Note> remaining) {
        if (!removed.hasImage()) {
            return;
        }
        for (final Note note : remaining) {
            if (removed.imageUri.equals(note.imageUri)) {
                return;
            }
        }
        try {
            mContext.getContentResolver().releasePersistableUriPermission(
                    Uri.parse(removed.imageUri), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (final RuntimeException e) {
            Log.w(TAG, "Could not release photo permission", e);
        }
    }

    public synchronized void editNote(final Context context, final long id) {
        final List<Note> notes = getNotes();
        Note targetNote = null;
        for (final Note note : notes) {
            if (note.id == id) {
                targetNote = note;
                break;
            }
        }
        if (targetNote == null) {
            return;
        }
        final Intent intent = new Intent(context, ClipboardNotesActivity.class);
        intent.putExtra("edit_note_id", id);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    /** Updates the last viewed page of a PDF note without touching updatedAt. */
    public synchronized void updateLastPage(final long id, final int page) {
        final List<Note> notes = getNotes();
        for (int i = 0; i < notes.size(); i++) {
            final Note note = notes.get(i);
            if (note.id == id) {
                if (note.lastPage == page) {
                    return;
                }
                notes.set(i, new Note(note.id, note.text, note.imageUri, note.format,
                        note.title, note.createdAt, note.updatedAt, page));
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

    private synchronized void saveNotes(final List<Note> notes) {
        final SharedPreferences prefs = prefs();
        if (prefs == null) {
            Log.w(TAG, "Cannot save clipboard notes while the device is locked");
            return;
        }
        final JSONArray array = new JSONArray();
        for (final Note note : notes) {
            final JSONObject object = new JSONObject();
            try {
                object.put(KEY_ID, note.id);
                object.put(KEY_TEXT, note.text);
                if (note.hasImage()) {
                    object.put(KEY_IMAGE, note.imageUri);
                }
                object.put(KEY_FORMAT, note.format);
                if (note.title != null) {
                    object.put(KEY_TITLE, note.title);
                }
                object.put(KEY_CREATED_AT, note.createdAt);
                object.put(KEY_UPDATED_AT, note.updatedAt);
                object.put(KEY_LAST_PAGE, note.lastPage);
            } catch (final JSONException e) {
                Log.e(TAG, "Failed to build clipboard note", e);
                continue;
            }
            array.put(object);
        }
        prefs.edit().putString(KEY_NOTES, array.toString()).apply();
    }
}
