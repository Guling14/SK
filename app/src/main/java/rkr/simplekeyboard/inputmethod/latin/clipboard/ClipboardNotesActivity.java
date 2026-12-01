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
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import rkr.simplekeyboard.inputmethod.R;

/**
 * Settings screen where clipboard notes can be added, edited and deleted.
 */
public final class ClipboardNotesActivity extends Activity {
    private static final int MENU_ADD = Menu.FIRST;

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
        return super.onOptionsItemSelected(item);
    }

    private void showEditDialog(final ClipboardNoteStore.Note note) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(3);
        input.setGravity(Gravity.TOP | Gravity.START);
        if (note != null) {
            input.setText(note.text);
            input.setSelection(input.getText().length());
        }

        final int padding = (int) (16 * getResources().getDisplayMetrics().density);
        final FrameLayout container = new FrameLayout(this);
        container.setPadding(padding, padding / 2, padding, 0);
        container.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(note == null ? R.string.clipboard_add_note : R.string.clipboard_edit_note)
                .setView(container)
                .setPositiveButton(R.string.clipboard_save, (dialog, which) -> {
                    final String text = input.getText().toString();
                    if (note == null) {
                        mStore.addNote(text);
                    } else {
                        mStore.updateNote(note.id, text);
                    }
                    reload();
                })
                .setNegativeButton(R.string.clipboard_cancel, null);
        if (note != null) {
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
            final TextView text = view.findViewById(R.id.clipboard_note_text);
            text.setText(mNotes.get(position).text);
            return view;
        }
    }
}
