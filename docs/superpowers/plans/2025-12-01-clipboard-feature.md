# Clipboard Feature Implementation Plan

**Goal:** Add a clipboard feature to load text and photo notes, triggered by long-pressing the comma key.

**Architecture:**
- Hook into the existing long-press mechanism in `PointerTracker`.
- When the comma key is long-pressed, instead of/in addition to standard long-press behavior, provide an option to open the clipboard.
- Since this is a keyboard, we'll need a way to input the copied data (either by pasting it into the input field or triggering a special input action).

**Tech Stack:**
- Android/Java (AOSP-based IME)

## Global Constraints
- Keyboard must remain functional and responsive.
- Long-press on comma is the dedicated trigger.

## Review Focus
- What happens if the clipboard is empty?
- Does it handle images properly, or just text? (User requested "teks dan foto" - text and photos). *Constraint: Android keyboards typically input text. How to "load" a photo? Maybe it means a note containing both? Or image-to-text? I will assume it means text for now and clarify if "photo" means inserting an image file.*
- Accessibility/Permissions for clipboard access.

---

### Task 1: Detect Long-Press on Comma

**Files:**
- Modify: `app/src/main/java/rkr/simplekeyboard/inputmethod/keyboard/PointerTracker.java`

**Interfaces:**
- Consumes: `Constants.CODE_COMMA`
- Produces: Trigger for clipboard dialog/action.

- [ ] **Step 1: Check for comma in `onLongPressed`**
Modify `onLongPressed` in `PointerTracker.java` to detect if the key code is `CODE_COMMA`.

- [ ] **Step 2: Implement clipboard trigger**
If `CODE_COMMA`, trigger a custom request (similar to `CODE_SPACE` -> `CUSTOM_CODE_SHOW_INPUT_METHOD_PICKER`).

### Task 2: Implement Clipboard Dialog/Action

**Files:**
- Create: `app/src/main/java/rkr/simplekeyboard/inputmethod/latin/ClipboardManager.java`

**Interfaces:**
- Consumes: Clipboard trigger from `PointerTracker`.
- Produces: Input of text/photo data to the editor.

- [ ] **Step 1: Create ClipboardManager**
- [ ] **Step 2: Implement clipboard content retrieval**
- [ ] **Step 3: Hook into `KeyboardActionListener`**

---
