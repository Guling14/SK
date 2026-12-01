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

import android.app.ActionBar;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import rkr.simplekeyboard.inputmethod.R;

/**
 * Settings screen where clipboard notes and photos can be added, edited and deleted.
 */
public final class ClipboardNotesActivity extends Activity {
    private static final String TAG = ClipboardNotesActivity.class.getSimpleName();
    private static final int MENU_ADD = Menu.FIRST;
    private static final int MENU_IMPORT_PHOTO = Menu.FIRST + 1;
    private static final int REQUEST_PICK_IMAGE = 1;

    private ClipboardNoteStore mStore;
    private NoteAdapter mAdapter;
    private ListView mListView;

    @Override
    protected void onCreate(final Bundle icicle) {
        super.onCreate(icicle);
        setContentView(R.layout.clipboard_notes_activity);
        setTitle(R.string.clipboard_manage_notes);

        final ActionBar actionBar = getActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
        }

        mStore = ClipboardNoteStore.getInstance(this);
        mAdapter = new NoteAdapter();
        mListView = findViewById(R.id.clipboard_notes_list);
        mListView.setEmptyView(findViewById(R.id.clipboard_notes_empty));
        mListView.setAdapter(mAdapter);
        mListView.setOnItemClickListener(
                (parent, view, position, id) -> showEditDialog(mAdapter.getItem(position)));
        mListView.setOnItemLongClickListener((parent, view, position, id) -> {
            showDeleteDialog(mAdapter.getItem(position));
            return true;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        mAdapter.setNotes(mStore.getNotes());
    }

    @Override
    public boolean onCreateOptionsMenu(final Menu menu) {
        menu.add(Menu.NONE, MENU_ADD, Menu.NONE, R.string.clipboard_add_note)
                .setIcon(android.R.drawable.ic_menu_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        menu.add(Menu.NONE, MENU_IMPORT_PHOTO, Menu.NONE, R.string.clipboard_import_photo)
                .setIcon(android.R.drawable.ic_menu_gallery)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        final int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            finish();
            return true;
        }
        if (itemId == MENU_ADD) {
            showEditDialog(null);
            return true;
        }
        if (itemId == MENU_IMPORT_PHOTO) {
            pickImage();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void pickImage() {
        final Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_PICK_IMAGE);
        } catch (final Exception e) {
            Log.w(TAG, "No document provider available", e);
        }
    }

    @Override
    protected void onActivityResult(final int requestCode, final int resultCode,
            final Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PICK_IMAGE || resultCode != RESULT_OK || data == null) {
            return;
        }
        final Uri uri = data.getData();
        if (uri == null) {
            return;
        }
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (final SecurityException e) {
            Log.w(TAG, "Could not persist photo permission", e);
        }
        mStore.addImageNote(uri.toString());
        reload();
    }

    private void showEditDialog(final ClipboardNoteStore.Note note) {
        final float density = getResources().getDisplayMetrics().density;
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(3);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setHint(R.string.clipboard_note_hint);
        if (note != null) {
            input.setText(note.text);
            input.setSelection(input.getText().length());
        }

        final LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        final int padding = (int) (16 * density);
        container.setPadding(padding, padding / 2, padding, 0);

        if (note != null && note.hasImage()) {
            final Bitmap bitmap = NoteImageUtils.loadThumbnail(this, note.imageUri, 960);
            if (bitmap != null) {
                final ImageView preview = new ImageView(this);
                preview.setImageBitmap(bitmap);
                preview.setAdjustViewBounds(true);
                preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
                preview.setMaxHeight((int) (200 * density));
                container.addView(preview, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }
        container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final boolean isNew = note == null;
        final AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(isNew ? R.string.clipboard_add_note : R.string.clipboard_edit_note)
                .setView(container)
                .setPositiveButton(R.string.clipboard_save, (dialog, which) -> {
                    final String text = input.getText().toString();
                    if (isNew) {
                        mStore.addNote(text);
                    } else {
                        mStore.updateNote(note.id, text);
                    }
                    reload();
                })
                .setNegativeButton(R.string.clipboard_cancel, null);
        if (!isNew) {
            builder.setNeutralButton(R.string.clipboard_delete,
                    (dialog, which) -> showDeleteDialog(note));
        }
        builder.show();
    }

    private void showDeleteDialog(final ClipboardNoteStore.Note note) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.clipboard_delete)
                .setMessage(R.string.clipboard_delete_confirm)
                .setPositiveButton(R.string.clipboard_delete, (dialog, which) -> {
                    mStore.deleteNote(note.id);
                    reload();
                })
                .setNegativeButton(R.string.clipboard_cancel, null)
                .show();
    }

    private final class NoteAdapter extends BaseAdapter {
        private final List<ClipboardNoteStore.Note> mNotes = new ArrayList<>();

        void setNotes(final List<ClipboardNoteStore.Note> notes) {
            mNotes.clear();
            mNotes.addAll(notes);
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return mNotes.size();
        }

        @Override
        public ClipboardNoteStore.Note getItem(final int position) {
            return mNotes.get(position);
        }

        @Override
        public long getItemId(final int position) {
            return mNotes.get(position).id;
        }

        @Override
        public View getView(final int position, final View convertView, final ViewGroup parent) {
            final View view = convertView != null ? convertView
                    : LayoutInflater.from(parent.getContext())
                            .inflate(R.layout.clipboard_note_item, parent, false);
            final ClipboardNoteStore.Note note = mNotes.get(position);
            final ImageView image = view.findViewById(R.id.clipboard_note_image);
            final TextView text = view.findViewById(R.id.clipboard_note_text);

            if (note.hasImage()) {
                final Bitmap bitmap =
                        NoteImageUtils.loadThumbnail(parent.getContext(), note.imageUri, 720);
                if (bitmap != null) {
                    image.setImageBitmap(bitmap);
                    image.setVisibility(View.VISIBLE);
                } else {
                    image.setVisibility(View.GONE);
                }
            } else {
                image.setVisibility(View.GONE);
            }
            text.setText(note.text);
            text.setVisibility(note.text.isEmpty() ? View.GONE : View.VISIBLE);
            return view;
        }
    }
}
