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
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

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
    private static final int REQUEST_PICK_PDF = 2;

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
                (parent, view, position, id) -> showEditDialogForNote(mAdapter.getItem(position)));
        mListView.setOnItemLongClickListener((parent, view, position, id) -> {
            showDeleteDialog(mAdapter.getItem(position));
            return true;
        });

        // Only on a fresh launch: after a configuration change the intent still carries the
        // extra, which would re-open the dialog every time.
        final long editNoteId = getIntent().getLongExtra("edit_note_id", -1);
        if (icicle == null && editNoteId != -1) {
            final List<ClipboardNoteStore.Note> notes = mStore.getNotes();
            for (final ClipboardNoteStore.Note note : notes) {
                if (note.id == editNoteId) {
                    showEditDialogForNote(note);
                    break;
                }
            }
        }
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
            showFormatPicker();
            return true;
        }
        if (itemId == MENU_IMPORT_PHOTO) {
            pickImage();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showFormatPicker() {
        final String[] formats = new String[] {
                getString(R.string.format_plain),
                getString(R.string.format_markdown),
                getString(R.string.format_latex),
                getString(R.string.format_drawing),
                getString(R.string.format_pdf)
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.choose_format)
                .setItems(formats, (dialog, which) -> {
                    switch (which) {
                        case 0: showPlainEditDialog(null); break;
                        case 1: showPreviewEditDialog(null, ClipboardNoteStore.FORMAT_MARKDOWN); break;
                        case 2: showPreviewEditDialog(null, ClipboardNoteStore.FORMAT_LATEX); break;
                        case 3: showDrawingDialog(); break;
                        case 4: pickPdf(); break;
                    }
                })
                .setNegativeButton(R.string.clipboard_cancel, null)
                .show();
    }

    private void showDrawingDialog() {
        Toast.makeText(this, R.string.drawing_coming_soon, Toast.LENGTH_SHORT).show();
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

    private void pickPdf() {
        final Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/pdf");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_PICK_PDF);
        } catch (final Exception e) {
            Log.w(TAG, "No PDF document provider available", e);
        }
    }

    @Override
    protected void onActivityResult(final int requestCode, final int resultCode,
            final Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        final Uri uri = data.getData();
        if (uri == null) {
            return;
        }
        if (requestCode == REQUEST_PICK_PDF) {
            persistReadPermission(uri, "PDF");
            mStore.addImageNote(uri.toString(), ClipboardNoteStore.FORMAT_PDF,
                    queryDisplayName(uri));
            reload();
            return;
        }
        if (requestCode != REQUEST_PICK_IMAGE) {
            return;
        }
        persistReadPermission(uri, "photo");
        mStore.addImageNote(uri.toString(), ClipboardNoteStore.FORMAT_PLAIN);
        reload();
    }

    private void persistReadPermission(final Uri uri, final String label) {
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (final SecurityException e) {
            Log.w(TAG, "Could not persist " + label + " permission", e);
        }
    }

    private String queryDisplayName(final Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                final int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    final String name = cursor.getString(index);
                    if (name != null && !name.isEmpty()) {
                        return name;
                    }
                }
            }
        } catch (final RuntimeException e) {
            Log.w(TAG, "Could not read PDF display name", e);
        }
        return "PDF";
    }

    private void showEditDialogForNote(final ClipboardNoteStore.Note note) {
        if (note.isPdf()) {
            showPdfTitleDialog(note);
        } else if (note.isLatex()) {
            showPreviewEditDialog(note, ClipboardNoteStore.FORMAT_LATEX);
        } else if (note.isMarkdown()) {
            showPreviewEditDialog(note, ClipboardNoteStore.FORMAT_MARKDOWN);
        } else {
            showPlainEditDialog(note);
        }
    }

    private void showPlainEditDialog(final ClipboardNoteStore.Note note) {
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

        final EditText titleInput = new EditText(this);
        titleInput.setSingleLine(true);
        titleInput.setHint(R.string.clipboard_title_hint);
        if (note != null && note.title != null) {
            titleInput.setText(note.title);
        }
        container.addView(titleInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
                    final String title = titleInput.getText().toString();
                    if (isNew) {
                        mStore.addNote(text, ClipboardNoteStore.FORMAT_PLAIN, title);
                    } else {
                        mStore.updateNote(note.id, text, ClipboardNoteStore.FORMAT_PLAIN, title);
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

    /**
     * Editor for notes that have a rendered preview (LaTeX or Markdown): a source field with a
     * live WebView preview underneath.
     */
    private void showPreviewEditDialog(final ClipboardNoteStore.Note note, final String format) {
        final boolean isLatex = ClipboardNoteStore.FORMAT_LATEX.equals(format);
        final float density = getResources().getDisplayMetrics().density;
        final LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        final int padding = (int) (16 * density);
        container.setPadding(padding, padding / 2, padding, 0);

        final EditText titleInput = new EditText(this);
        titleInput.setSingleLine(true);
        titleInput.setHint(R.string.clipboard_title_hint);
        if (note != null && note.title != null) {
            titleInput.setText(note.title);
        }
        container.addView(titleInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Source editor
        final TextView sourceLabel = new TextView(this);
        sourceLabel.setText(isLatex ? R.string.latex_source : R.string.markdown_source);
        sourceLabel.setTextSize(14);
        sourceLabel.setPadding(0, 0, 0, (int) (4 * density));
        container.addView(sourceLabel);

        final EditText sourceInput = new EditText(this);
        sourceInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        sourceInput.setMinLines(5);
        sourceInput.setGravity(Gravity.TOP | Gravity.START);
        sourceInput.setHint(isLatex ? R.string.latex_source : R.string.markdown_source);
        sourceInput.setTypeface(android.graphics.Typeface.MONOSPACE);
        if (note != null) {
            sourceInput.setText(note.text);
            sourceInput.setSelection(sourceInput.getText().length());
        }
        container.addView(sourceInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Preview label
        final TextView previewLabel = new TextView(this);
        previewLabel.setText(isLatex ? R.string.latex_preview : R.string.markdown_preview);
        previewLabel.setTextSize(14);
        previewLabel.setPadding(0, (int) (16 * density), 0, (int) (4 * density));
        container.addView(previewLabel);

        // Preview WebView
        final WebView previewWebView = new WebView(this);
        previewWebView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (200 * density)));
        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable renderNow = () -> {
            final String source = sourceInput.getText().toString();
            if (isLatex) {
                LatexRenderer.renderToWebView(this, previewWebView, source);
            } else {
                MarkdownRenderer.renderToWebView(this, previewWebView, source);
            }
        };

        // Live preview update
        sourceInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(android.text.Editable s) {
                handler.removeCallbacks(renderNow);
                handler.postDelayed(renderNow, 300);
            }
        });

        // Initial render
        if (note != null && note.text != null) {
            renderNow.run();
        }

        container.addView(previewWebView);

        final boolean isNew = note == null;
        final AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(isNew ? R.string.clipboard_add_note : R.string.clipboard_edit_note)
                .setView(container)
                .setPositiveButton(R.string.clipboard_save, (dialog, which) -> {
                    final String text = sourceInput.getText().toString();
                    final String title = titleInput.getText().toString();
                    if (isNew) {
                        mStore.addNote(text, format, title);
                    } else {
                        mStore.updateNote(note.id, text, format, title);
                    }
                    reload();
                })
                .setNegativeButton(R.string.clipboard_cancel, null)
                // Stop the pending preview and free the WebView, whichever way the dialog closes.
                .setOnDismissListener(dialog -> {
                    handler.removeCallbacksAndMessages(null);
                    container.removeView(previewWebView);
                    previewWebView.destroy();
                });
        if (!isNew) {
            builder.setNeutralButton(R.string.clipboard_delete,
                    (dialog, which) -> showDeleteDialog(note));
        }
        builder.show();
    }

    private void showPdfTitleDialog(final ClipboardNoteStore.Note note) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(R.string.clipboard_title_hint);
        if (note.title != null) {
            input.setText(note.title);
            input.setSelection(input.getText().length());
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.clipboard_edit_note)
                .setView(input)
                .setPositiveButton(R.string.clipboard_save, (dialog, which) -> {
                    mStore.updateNote(note.id, note.text, note.format,
                            input.getText().toString());
                    reload();
                })
                .setNegativeButton(R.string.clipboard_cancel, null)
                .show();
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
            final TextView title = view.findViewById(R.id.clipboard_note_title);
            title.setText(note.getDisplayTitle());

            if (note.isPdf()) {
                final Bitmap bitmap =
                        PdfUtils.loadThumbnail(parent.getContext(), note.imageUri, 720);
                if (bitmap != null) {
                    image.setImageBitmap(bitmap);
                    image.setVisibility(View.VISIBLE);
                } else {
                    image.setVisibility(View.GONE);
                }
                text.setVisibility(View.GONE);
            } else if (note.hasImage()) {
                final Bitmap bitmap =
                        NoteImageUtils.loadThumbnail(parent.getContext(), note.imageUri, 720);
                if (bitmap != null) {
                    image.setImageBitmap(bitmap);
                    image.setVisibility(View.VISIBLE);
                    text.setVisibility(View.GONE);
                } else {
                    image.setVisibility(View.GONE);
                    text.setText(note.text);
                    text.setVisibility(note.text.isEmpty() ? View.GONE : View.VISIBLE);
                }
            } else if (note.isLatex()) {
                // Show LaTeX source preview (first 2 lines)
                image.setVisibility(View.GONE);
                String preview = note.text;
                if (preview != null && preview.length() > 100) {
                    preview = preview.substring(0, 100) + "...";
                }
                text.setText(preview);
                text.setVisibility(View.VISIBLE);
            } else if (note.isMarkdown()) {
                // Show rendered markdown preview
                image.setVisibility(View.GONE);
                text.setText(MarkdownRenderer.renderToSpanned(note.text));
                text.setVisibility(View.VISIBLE);
            } else {
                image.setVisibility(View.GONE);
                text.setText(note.text);
                text.setVisibility(note.text.isEmpty() ? View.GONE : View.VISIBLE);
            }
            return view;
        }
    }
}
