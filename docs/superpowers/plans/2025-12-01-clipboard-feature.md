# Clipboard Feature Implementation Plan

**Goal:** Long-pressing the comma key in the IME opens the user's clipboard notes as their own
scrollable screen, and the notes themselves are managed (add / edit / delete) from the app's
settings.

**Status:** Implemented.

## Architecture

- **Trigger:** `PointerTracker.onLongPressed()` detects `Constants.CODE_COMMA` and calls
  `KeyboardActionListener.onCustomRequest(Constants.CUSTOM_CODE_SHOW_CLIPBOARD)`.
- **Feature switch:** `LatinIME.isClipboardEnabled()` reads the `clipboard_enabled` preference
  (Settings > Clipboard) before opening the panel.
- **Storage:** `latin/clipboard/ClipboardNoteStore.java` keeps the notes in a private
  `SharedPreferences` file (`clipboard_notes`) as a JSON array, so the settings app and the IME
  share one list.
- **Settings CRUD:** `latin/clipboard/ClipboardNotesActivity.java` (reached from
  Settings > Clipboard > "Clipboard notes") lists notes; tapping a note opens an edit dialog with
  Save / Delete, and the action bar "+" adds a new note.
- **Keyboard panel:** `input_view.xml` (+ `layout-v28`) contains a hidden `clipboard_panel`:
  black background, header with title and Close, and a `ListView` of note cards. Each card is a
  bordered box (`drawable/clipboard_note_card_dark.xml`). The panel is shown by
  `KeyboardSwitcher.showClipboardView()` at the height of the keyboard, so it behaves as its own
  screen and scrolls freely. Tapping a card inserts its text with `LatinIME.onTextInput()`.
- The first card is the current system clipboard text (when non-empty); the saved notes follow.

## Constraints

- The keyboard must stay responsive: the panel is a sibling view that is toggled with
  `setVisibility`, never a `setInputView()` replacement.
- Notes are text only. Pasting images into arbitrary input fields is not supported by most apps
  (it needs `InputConnection.commitContent` agreement from the target app).

## Follow-ups

- Optional image notes: store a content URI, render a thumbnail in the card, and commit it via
  `InputConnectionCompat.commitContent` when the editor supports it.
- Add Indonesian translations for the new clipboard strings in `values-in/strings.xml`.
