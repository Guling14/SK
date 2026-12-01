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
- **Keyboard panel (Spatial Clipboard):** `input_view.xml` (+ `layout-v28`) contains a hidden
  `clipboard_panel`: black background, header with title, Reset and Close, and a
  `ClipboardCanvasView` — an infinite canvas that holds note cards at free positions. Each card is
  a bordered box (`drawable/clipboard_note_card_dark.xml`, 200dp wide). The panel is shown by
  `KeyboardSwitcher.showClipboardView()` at the height of the keyboard, so it behaves as its own
  screen without covering the app.
- Gestures on the canvas: drag empty space pans, pinch zooms (0.4x–2x around the fingers), drag a
  card moves it, tap pastes, long press opens the note zoom overlay. Card positions are stored in
  the note JSON (`x`, `y` in dp) by `ClipboardNoteStore.updatePosition`; new notes land in the
  first free grid slot (`findFreeSpot`). Reset returns the canvas to the origin at 1x.
- Tapping a card inserts its text (`LatinIME.onTextInput`) or sends its photo
  (`LatinIME.commitImageNote` → `InputConnection.commitContent`); long-pressing a card opens a
  zoom overlay (`clipboard_zoom_overlay`) with the note at 22sp / full-size photo.
- The current system clipboard text is a transient card with no saved position (when non-empty).
- **Photos:** `ClipboardNotesActivity` imports photos with `ACTION_OPEN_DOCUMENT` and keeps a
  persistable read permission. The URI is stored in the note (`image` key in the JSON), thumbnails
  are decoded by `NoteImageUtils` with an `LruCache`. Editors that do not accept photos show a
  toast instead of failing.

## Constraints

- The keyboard must stay responsive: the panel is a sibling view that is toggled with
  `setVisibility`, never a `setInputView()` replacement.
- Photos can only be inserted into editors that support `InputConnection.commitContent`.

## Follow-ups

- Add Indonesian translations for the new clipboard strings in `values-in/strings.xml`.
