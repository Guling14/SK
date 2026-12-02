# Note Titles Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every clipboard note can have a custom title, shown on the note card in both "Kelola Catatan" and the keyboard clipboard panel.

**Architecture:** The note model already stores a `title` and `getDisplayTitle()` already falls back to the first 30 characters, `"PDF"`, or `"Gambar"`. No storage change is needed. Add a title `TextView` to both card layouts, fill it from `getDisplayTitle()`, and add an optional title field to the add/edit dialogs plus a title-only dialog for PDFs.

**Tech Stack:** Java, Android SDK, existing `SharedPreferences` JSON store and `Note` model. No new dependencies, no schema change, no new screens.

**Spec:** Design approved in conversation on 2026-12-02; it is summarized in Architecture, Global Constraints, and the task bodies.

## Global Constraints

- `minSdkVersion 24`, existing `compileSdk 37`.
- No new Gradle dependencies, no new Activity/Manifest entry, no storage/schema change.
- Title is optional: empty means `Note.getDisplayTitle()` fallback everywhere.
- Titles show in both the "Kelola Catatan" list and the keyboard clipboard panel.
- Titles are edited only from "Kelola Catatan"; the keyboard panel stays read-only.
- There is no unit-test harness in this repo. Each task's verification is `gradlew.bat assembleDebug` plus the task's manual check on a device/emulator.

## Review Focus

- Long or whitespace-only titles: one-line ellipsis, no card height change, empty falls back.
- Clearing an existing title: all screens show the fallback, never a blank title row.
- Notes saved before this change (no title): fallback renders, no crash.
- PDF cards: title and first-page thumbnail coexist without duplicating the title; empty title shows `"PDF"`.
- Keyboard panel space: image and PDF cards keep the title on one line while the existing content stays readable.

---

### Task 1: Show titles on note cards

**Files:**
- Modify: `app/src/main/res/layout/clipboard_note_item.xml`
- Modify: `app/src/main/res/layout/clipboard_note_item_dark.xml`
- Modify: `app/src/main/java/rkr/simplekeyboard/inputmethod/latin/clipboard/ClipboardNotesActivity.java`
- Modify: `app/src/main/java/rkr/simplekeyboard/inputmethod/keyboard/KeyboardSwitcher.java`

**Interfaces:**
- Consumes: `ClipboardNoteStore.Note.getDisplayTitle(): String` (already exists).
- Produces: card view id `clipboard_note_title` in both card layouts.

- [ ] **Step 1: Add the title view to both card layouts**

In `clipboard_note_item.xml` and `clipboard_note_item_dark.xml`, add this as the first child of the `clipboard_note_card` `LinearLayout` (before `clipboard_note_image`):

```xml
<TextView
    android:id="@+id/clipboard_note_title"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_marginBottom="4dp"
    android:ellipsize="end"
    android:maxLines="1"
    android:textColor="#212121"
    android:textSize="12sp"
    android:textStyle="bold" />
```

- [ ] **Step 2: Fill the title in "Kelola Catatan"**

In `ClipboardNotesActivity.NoteAdapter.getView`, after finding `text`, find the title view and set it from the model:

```java
final TextView title = view.findViewById(R.id.clipboard_note_title);
title.setText(note.getDisplayTitle());
```

In the `note.isPdf()` branch, the title now carries the text, so always hide the content `TextView`; show the thumbnail when it renders:

```java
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
}
```

- [ ] **Step 3: Fill the title in the keyboard panel**

In `KeyboardSwitcher.createNoteCard`, after finding `textView`, find and fill the title view:

```java
final TextView titleView = card.findViewById(R.id.clipboard_note_title);
if (titleView != null) {
    titleView.setText(note.getDisplayTitle());
}
```

In the `note.isPdf()` branch, stop putting the title into the content view; the title row owns it now:

```java
if (note.isPdf()) {
    final Bitmap bitmap = PdfUtils.loadThumbnail(mLatinIME, note.imageUri, 720);
    if (bitmap != null) {
        image.setImageBitmap(bitmap);
        image.setVisibility(View.VISIBLE);
    } else {
        image.setVisibility(View.GONE);
    }
    if (textView != null) {
        textView.setVisibility(View.GONE);
    }
    card.setOnClickListener(v -> showZoomOverlay(note));
}
```

- [ ] **Step 4: Build and manual check**

Run: `gradlew.bat assembleDebug`
Expected: `BUILD SUCCESSFUL`.

On device/emulator: Settings → Catatan → Kelola Catatan. Expected: every card shows a bold one-line title above its content or thumbnail; a long first line is ellipsized; a PDF card shows its file name plus the first page; open the keyboard clipboard panel (long-press comma) and confirm the same titles render above card content, with no clipped card content.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/res/layout/clipboard_note_item.xml app/src/main/res/layout/clipboard_note_item_dark.xml app/src/main/java/rkr/simplekeyboard/inputmethod/latin/clipboard/ClipboardNotesActivity.java app/src/main/java/rkr/simplekeyboard/inputmethod/keyboard/KeyboardSwitcher.java
git commit -m "feat(clipboard): show note titles on cards"
```

---

### Task 2: Edit note titles

**Files:**
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/java/rkr/simplekeyboard/inputmethod/latin/clipboard/ClipboardNotesActivity.java`

**Interfaces:**
- Consumes: `ClipboardNoteStore.addNote(String text, String format, String title)`, `updateNote(long id, String text, String format, String title)` (already exist; a `null` title keeps the old one, `""` clears it).
- Produces: no new public API.

- [ ] **Step 1: Add the hint string**

In `values/strings.xml`, next to the other clipboard strings:

```xml
<string name="clipboard_title_hint">Judul (opsional)</string>
```

- [ ] **Step 2: Add a title field to the plain and image note dialog**

In `ClipboardNotesActivity.showPlainEditDialog`, create the title input and add it immediately after the `container` is created (before the image preview and content input):

```java
final EditText titleInput = new EditText(this);
titleInput.setSingleLine(true);
titleInput.setHint(R.string.clipboard_title_hint);
if (note != null && note.title != null) {
    titleInput.setText(note.title);
}
container.addView(titleInput, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
```

Add it immediately after `container` is created (before the image preview and content input), and pass its value on save:

```java
final String title = titleInput.getText().toString();
if (isNew) {
    mStore.addNote(text, ClipboardNoteStore.FORMAT_PLAIN, title);
} else {
    mStore.updateNote(note.id, text, ClipboardNoteStore.FORMAT_PLAIN, title);
}
```

- [ ] **Step 3: Add a title field to the LaTeX and Markdown dialog**

In `ClipboardNotesActivity.showPreviewEditDialog`, add the same `titleInput` block to the container before `sourceLabel`, and pass the title on save:

```java
if (isNew) {
    mStore.addNote(text, format, titleInput.getText().toString());
} else {
    mStore.updateNote(note.id, text, format, titleInput.getText().toString());
}
```

- [ ] **Step 4: Add a rename dialog for PDF notes**

Replace the PDF toast in `showEditDialogForNote` with a call to a new method:

```java
if (note.isPdf()) {
    showPdfTitleDialog(note);
} else if (note.isLatex()) {
```

Add the method next to `showDeleteDialog`:

```java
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
            .setPositiveButton(R.string.clipboard_save, (dialog, which) ->
                    mStore.updateNote(note.id, note.text, note.format,
                            input.getText().toString()))
            .setNegativeButton(R.string.clipboard_cancel, null)
            .show();
}
```

- [ ] **Step 5: Build and manual check**

Run: `gradlew.bat assembleDebug`
Expected: `BUILD SUCCESSFUL`.

On device/emulator: create a plain note with a title; edit it and clear the title. Expected: the custom title appears on both cards; clearing it restores the auto title in both places. Do the same for Markdown/LaTeX. Tap a PDF card and rename it; expected: the new title appears in both places, and clearing it shows `"PDF"`. Add a title with very long text; expected: one-line ellipsis, no layout break.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/res/values/strings.xml app/src/main/java/rkr/simplekeyboard/inputmethod/latin/clipboard/ClipboardNotesActivity.java
git commit -m "feat(clipboard): edit note titles"
```
