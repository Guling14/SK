/*
 * Copyright (C) 2008 The Android Open Source Project
 * Copyright (C) 2025 Raimondas Rimkus
 * Copyright (C) 2024 wittmane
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

package rkr.simplekeyboard.inputmethod.keyboard;

import android.content.Context;
import android.content.res.Resources;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import android.view.MenuItem;

import rkr.simplekeyboard.inputmethod.R;
import rkr.simplekeyboard.inputmethod.event.Event;
import rkr.simplekeyboard.inputmethod.keyboard.KeyboardLayoutSet.KeyboardLayoutSetException;
import rkr.simplekeyboard.inputmethod.keyboard.internal.KeyboardState;
import rkr.simplekeyboard.inputmethod.keyboard.internal.KeyboardTextsSet;
import rkr.simplekeyboard.inputmethod.latin.InputView;
import rkr.simplekeyboard.inputmethod.latin.LatinIME;
import rkr.simplekeyboard.inputmethod.latin.RichInputMethodManager;
import rkr.simplekeyboard.inputmethod.latin.clipboard.ClipboardNoteStore;
import rkr.simplekeyboard.inputmethod.latin.clipboard.LatexRenderer;
import rkr.simplekeyboard.inputmethod.latin.clipboard.MarkdownRenderer;
import rkr.simplekeyboard.inputmethod.latin.clipboard.NoteImageUtils;
import rkr.simplekeyboard.inputmethod.latin.clipboard.PdfUtils;
import rkr.simplekeyboard.inputmethod.latin.settings.Settings;
import rkr.simplekeyboard.inputmethod.latin.settings.SettingsValues;
import rkr.simplekeyboard.inputmethod.latin.utils.CapsModeUtils;
import rkr.simplekeyboard.inputmethod.latin.utils.LanguageOnSpacebarUtils;
import rkr.simplekeyboard.inputmethod.latin.utils.RecapitalizeStatus;
import rkr.simplekeyboard.inputmethod.latin.utils.ResourceUtils;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class KeyboardSwitcher implements KeyboardState.SwitchActions {
    private static final String TAG = KeyboardSwitcher.class.getSimpleName();

    private MainKeyboardView mKeyboardView;
    private View mInputView;
    /** Lazily created WebView for LaTeX/Markdown in the zoom overlay; null when not shown. */
    private WebView mZoomWebView;
    /** State for the PDF reader shown in the zoom overlay. */
    private volatile String mPdfUri;
    private int mPdfPage;
    private volatile int mPdfPageCount;
    private long mPdfNoteId = -1;
    private volatile int mPdfGeneration;
    private File mPdfPageFile;
    private final ExecutorService mPdfExecutor = Executors.newSingleThreadExecutor();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private LatinIME mLatinIME;
    private RichInputMethodManager mRichImm;

    private KeyboardState mState;

    private KeyboardLayoutSet mKeyboardLayoutSet;
    // TODO: The following {@link KeyboardTextsSet} should be in {@link KeyboardLayoutSet}.
    private final KeyboardTextsSet mKeyboardTextsSet = new KeyboardTextsSet();

    private KeyboardTheme mKeyboardTheme;
    private Context mThemeContext;

    private static final KeyboardSwitcher sInstance = new KeyboardSwitcher();

    public static KeyboardSwitcher getInstance() {
        return sInstance;
    }

    private KeyboardSwitcher() {
        // Intentional empty constructor for singleton.
    }

    public static void init(final LatinIME latinIme) {
        sInstance.initInternal(latinIme);
    }

    private void initInternal(final LatinIME latinIme) {
        mLatinIME = latinIme;
        mRichImm = RichInputMethodManager.getInstance();
        mState = new KeyboardState(this);
    }

    public void updateKeyboardTheme() {
        final boolean themeUpdated = updateKeyboardThemeAndContextThemeWrapper(
                mLatinIME, KeyboardTheme.getKeyboardTheme(mLatinIME));
        if (themeUpdated && mKeyboardView != null) {
            mLatinIME.setInputView(onCreateInputView());
        }
    }

    public void onConfigurationChanged() {
        mKeyboardTheme = KeyboardTheme.getKeyboardTheme(mLatinIME);
        mThemeContext = new ContextThemeWrapper(mLatinIME, mKeyboardTheme.mStyleId);
        KeyboardLayoutSet.onKeyboardThemeChanged();
        if (mKeyboardView != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            // Live color pallet reloading doesn't work, need to rerender the View
            mLatinIME.setInputView(onCreateInputView());
        }
    }

    private boolean updateKeyboardThemeAndContextThemeWrapper(final Context context,
            final KeyboardTheme keyboardTheme) {
        if (mThemeContext == null || !keyboardTheme.equals(mKeyboardTheme)) {
            mKeyboardTheme = keyboardTheme;
            mThemeContext = new ContextThemeWrapper(context, keyboardTheme.mStyleId);
            KeyboardLayoutSet.onKeyboardThemeChanged();
            return true;
        }
        return false;
    }

    public void loadKeyboard(final EditorInfo editorInfo, final SettingsValues settingsValues,
            final int currentAutoCapsState, final int currentRecapitalizeState) {
        hideClipboardView();
        final KeyboardLayoutSet.Builder builder = new KeyboardLayoutSet.Builder(
                mThemeContext, editorInfo);
        final Resources res = mThemeContext.getResources();
        final int keyboardWidth = mLatinIME.getMaxWidth();
        final int keyboardHeight = ResourceUtils.getKeyboardHeight(res, settingsValues);
        final int keyboardBottomOffset = ResourceUtils.getKeyboardBottomOffset(res, settingsValues);
        builder.setKeyboardTheme(mKeyboardTheme.mThemeId);
        builder.setKeyboardGeometry(keyboardWidth, keyboardHeight, keyboardBottomOffset);
        builder.setSubtype(mRichImm.getCurrentSubtype());
        builder.setLanguageSwitchKeyEnabled(mLatinIME.shouldShowLanguageSwitchKey());
        builder.setShowSpecialChars(settingsValues.mShowSpecialChars);
        builder.setShowNumberRow(settingsValues.mShowNumberRow);
        mKeyboardLayoutSet = builder.build();
        try {
            mState.onLoadKeyboard(currentAutoCapsState, currentRecapitalizeState);
            mKeyboardTextsSet.setLocale(mRichImm.getCurrentSubtype().getLocaleObject(),
                    mThemeContext);
        } catch (KeyboardLayoutSetException e) {
            Log.w(TAG, "loading keyboard failed: " + e.mKeyboardId, e.getCause());
        }
    }

    public void onHideWindow() {
        if (mKeyboardView != null) {
            mKeyboardView.onHideWindow();
        }
    }

    private void setKeyboard(
            final int keyboardId,
            final KeyboardSwitchState toggleState) {
        final SettingsValues currentSettingsValues = Settings.getInstance().getCurrent();
        setMainKeyboardFrame(currentSettingsValues, toggleState);
        // TODO: pass this object to setKeyboard instead of getting the current values.
        final MainKeyboardView keyboardView = mKeyboardView;
        final Keyboard oldKeyboard = keyboardView.getKeyboard();
        final Keyboard newKeyboard = mKeyboardLayoutSet.getKeyboard(keyboardId);
        keyboardView.setKeyboard(newKeyboard);
        keyboardView.setKeyPreviewPopupEnabled(
                currentSettingsValues.mKeyPreviewPopupOn,
                currentSettingsValues.mKeyPreviewPopupDismissDelay);
        final boolean subtypeChanged = (oldKeyboard == null)
                || !newKeyboard.mId.mSubtype.equals(oldKeyboard.mId.mSubtype);
        final int languageOnSpacebarFormatType = LanguageOnSpacebarUtils
                .getLanguageOnSpacebarFormatType(newKeyboard.mId.mSubtype);
        keyboardView.startDisplayLanguageOnSpacebar(subtypeChanged, languageOnSpacebarFormatType);
    }

    public Keyboard getKeyboard() {
        if (mKeyboardView != null) {
            return mKeyboardView.getKeyboard();
        }
        return null;
    }

    // TODO: Remove this method. Come up with a more comprehensive way to reset the keyboard layout
    // when a keyboard layout set doesn't get reloaded in LatinIME.onStartInputViewInternal().
    public void resetKeyboardStateToAlphabet(final int currentAutoCapsState,
            final int currentRecapitalizeState) {
        mState.onResetKeyboardStateToAlphabet(currentAutoCapsState, currentRecapitalizeState);
    }

    public void onPressKey(final int code, final boolean isSinglePointer,
            final int currentAutoCapsState, final int currentRecapitalizeState) {
        mState.onPressKey(code, isSinglePointer, currentAutoCapsState, currentRecapitalizeState);
    }

    public void onReleaseKey(final int code, final boolean withSliding,
            final int currentAutoCapsState, final int currentRecapitalizeState) {
        mState.onReleaseKey(code, withSliding, currentAutoCapsState, currentRecapitalizeState);
    }

    public void onFinishSlidingInput(final int currentAutoCapsState,
            final int currentRecapitalizeState) {
        mState.onFinishSlidingInput(currentAutoCapsState, currentRecapitalizeState);
    }

    // Implements {@link KeyboardState.SwitchActions}.
    @Override
    public void setAlphabetKeyboard() {
        if (DEBUG_ACTION) {
            Log.d(TAG, "setAlphabetKeyboard");
        }
        setKeyboard(KeyboardId.ELEMENT_ALPHABET, KeyboardSwitchState.OTHER);
    }

    // Implements {@link KeyboardState.SwitchActions}.
    @Override
    public void setAlphabetManualShiftedKeyboard() {
        if (DEBUG_ACTION) {
            Log.d(TAG, "setAlphabetManualShiftedKeyboard");
        }
        setKeyboard(KeyboardId.ELEMENT_ALPHABET_MANUAL_SHIFTED, KeyboardSwitchState.OTHER);
    }

    // Implements {@link KeyboardState.SwitchActions}.
    @Override
    public void setAlphabetAutomaticShiftedKeyboard() {
        if (DEBUG_ACTION) {
            Log.d(TAG, "setAlphabetAutomaticShiftedKeyboard");
        }
        setKeyboard(KeyboardId.ELEMENT_ALPHABET_AUTOMATIC_SHIFTED, KeyboardSwitchState.OTHER);
    }

    // Implements {@link KeyboardState.SwitchActions}.
    @Override
    public void setAlphabetShiftLockedKeyboard() {
        if (DEBUG_ACTION) {
            Log.d(TAG, "setAlphabetShiftLockedKeyboard");
        }
        setKeyboard(KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCKED, KeyboardSwitchState.OTHER);
    }

    // Implements {@link KeyboardState.SwitchActions}.
    @Override
    public void setSymbolsKeyboard() {
        if (DEBUG_ACTION) {
            Log.d(TAG, "setSymbolsKeyboard");
        }
        setKeyboard(KeyboardId.ELEMENT_SYMBOLS, KeyboardSwitchState.OTHER);
    }

    // Implements {@link KeyboardState.SwitchActions}.
    @Override
    public void setSymbolsShiftedKeyboard() {
        if (DEBUG_ACTION) {
            Log.d(TAG, "setSymbolsShiftedKeyboard");
        }
        setKeyboard(KeyboardId.ELEMENT_SYMBOLS_SHIFTED, KeyboardSwitchState.SYMBOLS_SHIFTED);
    }

    public boolean isImeSuppressedByHardwareKeyboard(
            final SettingsValues settingsValues,
            final KeyboardSwitchState toggleState) {
        return settingsValues.mHasHardwareKeyboard && toggleState == KeyboardSwitchState.HIDDEN;
    }

    private void setMainKeyboardFrame(
            final SettingsValues settingsValues,
            final KeyboardSwitchState toggleState) {
        final int visibility =  isImeSuppressedByHardwareKeyboard(settingsValues, toggleState)
                ? View.GONE : View.VISIBLE;
        mKeyboardView.setVisibility(visibility);
    }

    public enum KeyboardSwitchState {
        HIDDEN(-1),
        SYMBOLS_SHIFTED(KeyboardId.ELEMENT_SYMBOLS_SHIFTED),
        OTHER(-1);

        final int mKeyboardId;

        KeyboardSwitchState(int keyboardId) {
            mKeyboardId = keyboardId;
        }
    }

    public KeyboardSwitchState getKeyboardSwitchState() {
        boolean hidden = mKeyboardLayoutSet == null
                || mKeyboardView == null
                || !mKeyboardView.isShown();
        if (hidden) {
            return KeyboardSwitchState.HIDDEN;
        } else if (isShowingKeyboardId(KeyboardId.ELEMENT_SYMBOLS_SHIFTED)) {
            return KeyboardSwitchState.SYMBOLS_SHIFTED;
        }
        return KeyboardSwitchState.OTHER;
    }

    // Future method for requesting an updating to the shift state.
    @Override
    public void requestUpdatingShiftState(final int autoCapsFlags, final int recapitalizeMode) {
        if (DEBUG_ACTION) {
            Log.d(TAG, "requestUpdatingShiftState: "
                    + " autoCapsFlags=" + CapsModeUtils.flagsToString(autoCapsFlags)
                    + " recapitalizeMode=" + RecapitalizeStatus.modeToString(recapitalizeMode));
        }
        mState.onUpdateShiftState(autoCapsFlags, recapitalizeMode);
    }

    // Implements {@link KeyboardState.SwitchActions}.
    @Override
    public void startDoubleTapShiftKeyTimer() {
        if (DEBUG_TIMER_ACTION) {
            Log.d(TAG, "startDoubleTapShiftKeyTimer");
        }
        final MainKeyboardView keyboardView = getMainKeyboardView();
        if (keyboardView != null) {
            keyboardView.startDoubleTapShiftKeyTimer();
        }
    }

    // Implements {@link KeyboardState.SwitchActions}.
    @Override
    public void cancelDoubleTapShiftKeyTimer() {
        if (DEBUG_TIMER_ACTION) {
            Log.d(TAG, "setAlphabetKeyboard");
        }
        final MainKeyboardView keyboardView = getMainKeyboardView();
        if (keyboardView != null) {
            keyboardView.cancelDoubleTapShiftKeyTimer();
        }
    }

    // Implements {@link KeyboardState.SwitchActions}.
    @Override
    public boolean isInDoubleTapShiftKeyTimeout() {
        if (DEBUG_TIMER_ACTION) {
            Log.d(TAG, "isInDoubleTapShiftKeyTimeout");
        }
        final MainKeyboardView keyboardView = getMainKeyboardView();
        return keyboardView != null && keyboardView.isInDoubleTapShiftKeyTimeout();
    }

    /**
     * Updates state machine to figure out when to automatically switch back to the previous mode.
     */
    public void onEvent(final Event event, final int currentAutoCapsState,
            final int currentRecapitalizeState) {
        mState.onEvent(event, currentAutoCapsState, currentRecapitalizeState);
    }

    public boolean isShowingKeyboardId(int... keyboardIds) {
        if (mKeyboardView == null || !mKeyboardView.isShown()) {
            return false;
        }
        int activeKeyboardId = mKeyboardView.getKeyboard().mId.mElementId;
        for (int keyboardId : keyboardIds) {
            if (activeKeyboardId == keyboardId) {
                return true;
            }
        }
        return false;
    }

    public boolean isShowingMoreKeysPanel() {
        return mKeyboardView.isShowingMoreKeysPanel();
    }

    public View getVisibleKeyboardView() {
        return mKeyboardView;
    }

    public MainKeyboardView getMainKeyboardView() {
        return mKeyboardView;
    }

    public void deallocateMemory() {
        if (mKeyboardView != null) {
            mKeyboardView.cancelAllOngoingEvents();
            mKeyboardView.deallocateMemory();
        }
    }

    public View onCreateInputView() {
        stopPdfReader();
        if (mKeyboardView != null) {
            mKeyboardView.closing();
        }

        updateKeyboardThemeAndContextThemeWrapper(
                mLatinIME, KeyboardTheme.getKeyboardTheme(mLatinIME /* context */));
        final InputView currentInputView = (InputView) LayoutInflater.from(mThemeContext).inflate(
                R.layout.input_view, null);

        destroyZoomWebView();
        mKeyboardView = currentInputView.findViewById(R.id.keyboard_view);
        mKeyboardView.setKeyboardActionListener(mLatinIME);
        mInputView = currentInputView;

        final View closeButton = currentInputView.findViewById(R.id.clipboard_close_button);
        if (closeButton != null) {
            closeButton.setOnClickListener(v -> hideClipboardView());
        }
        final View zoomOverlay = currentInputView.findViewById(R.id.clipboard_zoom_overlay);
        if (zoomOverlay != null) {
            zoomOverlay.setOnClickListener(v -> hideZoomOverlay(zoomOverlay));
            final View zoomClose = currentInputView.findViewById(R.id.clipboard_zoom_close);
            if (zoomClose != null) {
                zoomClose.setOnClickListener(v -> hideZoomOverlay(zoomOverlay));
            }
        }
        return currentInputView;
    }

    public void showClipboardView() {
        if (mInputView == null) {
            return;
        }
        final View panel = mInputView.findViewById(R.id.clipboard_panel);
        final View scrollView = mInputView.findViewById(R.id.clipboard_scroll);
        final GridLayout content = mInputView.findViewById(R.id.clipboard_content);
        final View emptyView = mInputView.findViewById(R.id.clipboard_empty);
        if (panel == null || content == null) {
            return;
        }

        content.removeAllViews();
        int count = 0;

        for (final ClipboardNoteStore.Note note :
                ClipboardNoteStore.getInstance(mLatinIME).getNotes()) {
            addGridCard(content, createNoteCard(note, note.id));
            count++;
        }

        final boolean isEmpty = count == 0;
        if (scrollView != null) {
            scrollView.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        }
        if (emptyView != null) {
            emptyView.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        }

        int height = mKeyboardView.getHeight();
        if (height <= 0) {
            height = mKeyboardView.getMeasuredHeight();
        }
        if (height > 0) {
            final ViewGroup.LayoutParams lp = panel.getLayoutParams();
            lp.height = height;
            panel.setLayoutParams(lp);
        }
        panel.setVisibility(View.VISIBLE);
        panel.bringToFront();
    }

    private void addGridCard(final GridLayout parent, final View card) {
        final GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = 0;
        lp.height = GridLayout.LayoutParams.WRAP_CONTENT;
        lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        lp.setMargins(8, 8, 8, 8);
        parent.addView(card, lp);
    }

    private View createNoteCard(final ClipboardNoteStore.Note note, final long noteId) {
        final View card = LayoutInflater.from(mThemeContext)
                .inflate(R.layout.clipboard_note_item_dark, (ViewGroup) mInputView, false);
        final ImageView image = card.findViewById(R.id.clipboard_note_image);
        final TextView textView = card.findViewById(R.id.clipboard_note_text);
        final TextView titleView = card.findViewById(R.id.clipboard_note_title);
        if (titleView != null) {
            titleView.setText(note.getDisplayTitle());
        }

        // Handle image notes (takes precedence for display)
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
        } else if (note.hasImage()) {
            final Bitmap bitmap = NoteImageUtils.loadThumbnail(mLatinIME, note.imageUri, 720);
            if (bitmap != null) {
                image.setImageBitmap(bitmap);
                image.setVisibility(View.VISIBLE);
                if (textView != null) {
                    textView.setVisibility(View.GONE);
                }
            } else {
                image.setVisibility(View.GONE);
                if (textView != null) {
                    textView.setText(note.text);
                    textView.setVisibility(note.text == null || note.text.isEmpty() ? View.GONE : View.VISIBLE);
                }
            }
        } else if (note.isLatex()) {
            // LaTeX: show the source right away and swap in the rendered bitmap once it is
            // ready. Rendering must not block here: this runs on the main thread, which the
            // WebView needs in order to render.
            image.setVisibility(View.GONE);
            if (textView != null) {
                textView.setText(note.text);
                textView.setVisibility(View.VISIBLE);
            }
            LatexRenderer.renderToBitmapAsync(mLatinIME, note.text, 300, 150, bitmap -> {
                if (bitmap == null) {
                    return; // keep showing the source text
                }
                image.setImageBitmap(bitmap);
                image.setVisibility(View.VISIBLE);
                if (textView != null) {
                    textView.setVisibility(View.GONE);
                }
            });
        } else if (note.isMarkdown()) {
            // Markdown: render as styled text
            if (textView != null) {
                textView.setText(MarkdownRenderer.renderToSpanned(note.text));
                textView.setVisibility(View.VISIBLE);
            }
            image.setVisibility(View.GONE);
        } else {
            // Plain text
            if (textView != null) {
                textView.setText(note.text);
                textView.setVisibility(note.text == null || note.text.isEmpty() ? View.GONE : View.VISIBLE);
            }
            image.setVisibility(View.GONE);
        }

        card.setTag(noteId);
        card.setOnLongClickListener(v -> {
            showZoomOverlay(note);
            return true;
        });
        return card;
    }

    private void showZoomOverlay(final ClipboardNoteStore.Note note) {
        if (mInputView == null) {
            return;
        }
        final View overlay = mInputView.findViewById(R.id.clipboard_zoom_overlay);
        if (overlay == null) {
            return;
        }
        final ImageView image = overlay.findViewById(R.id.clipboard_zoom_image);
        final TextView textView = overlay.findViewById(R.id.clipboard_zoom_text);
        final View scroll = overlay.findViewById(R.id.clipboard_zoom_scroll);

        if (!note.isPdf()) {
            stopPdfReader();
            final View pdfNav = overlay.findViewById(R.id.clipboard_pdf_nav);
            if (pdfNav != null) {
                pdfNav.setVisibility(View.GONE);
            }
        }

        if (note.isPdf()) {
            showPdfReader(note, overlay);
        } else if (!note.hasImage() && (note.isLatex() || note.isMarkdown()) && overlay instanceof ViewGroup) {
            // LaTeX / Markdown: render in a WebView that sits next to the (untouched) text views.
            final WebView webView = obtainZoomWebView((ViewGroup) overlay);
            setBottomInset(webView, 0);
            if (note.isLatex()) {
                LatexRenderer.renderToWebView(mLatinIME, webView, note.text);
            } else {
                MarkdownRenderer.renderToWebView(mLatinIME, webView, note.text);
            }
            webView.setVisibility(View.VISIBLE);
            if (scroll != null) {
                scroll.setVisibility(View.GONE);
            }
        } else {
            destroyZoomWebView();
            if (scroll != null) {
                scroll.setVisibility(View.VISIBLE);
            }
            if (note.hasImage()) {
                final Bitmap bitmap = NoteImageUtils.loadThumbnail(mLatinIME, note.imageUri, 1440);
                if (image != null) {
                    if (bitmap != null) {
                        image.setImageBitmap(bitmap);
                        image.setVisibility(View.VISIBLE);
                    } else {
                        image.setVisibility(View.GONE);
                    }
                }
            } else if (image != null) {
                image.setVisibility(View.GONE);
            }
            if (textView != null) {
                textView.setText(note.text);
                textView.setVisibility(note.text == null || note.text.isEmpty() ? View.GONE : View.VISIBLE);
            }
        }

        final View menuBtn = overlay.findViewById(R.id.clipboard_zoom_menu);
        if (menuBtn != null) {
            menuBtn.setOnClickListener(v -> {
                final PopupMenu popup = new PopupMenu(mLatinIME, v);
                // Add "Salin Sumber" for LaTeX/Markdown
                if (note.isLatex()) {
                    popup.getMenu().add(R.string.copy_latex).setOnMenuItemClickListener(item -> {
                        copyToClipboard(note.text);
                        return true;
                    });
                } else if (note.isMarkdown()) {
                    popup.getMenu().add(R.string.copy_markdown).setOnMenuItemClickListener(item -> {
                        copyToClipboard(note.text);
                        return true;
                    });
                }
                popup.getMenu().add(R.string.clipboard_delete).setOnMenuItemClickListener(item -> {
                    ClipboardNoteStore.getInstance(mLatinIME).deleteNote(note.id);
                    hideClipboardView();
                    showClipboardView();
                    return true;
                });
                popup.show();
            });
        }
        overlay.setVisibility(View.VISIBLE);
        overlay.bringToFront();
    }

    /** Shows {@code note} in the zoom overlay as a paginated PDF reader. */
    private void showPdfReader(final ClipboardNoteStore.Note note, final View overlay) { android.util.Log.d("PdfDiag", "showPdfReader called, overlay=" + overlay);
        stopPdfReader();
        mPdfUri = note.imageUri;
        mPdfNoteId = note.id;
        mPdfPage = Math.max(0, note.lastPage);
        mPdfPageCount = 0;
        final String prefetchUri = note.imageUri;
        final int prefetchGen = mPdfGeneration;
        mPdfExecutor.execute(() -> {
            final int count = PdfUtils.getPageCount(mLatinIME, prefetchUri);
            mMainHandler.post(() -> {
                if (prefetchGen != mPdfGeneration) return;
                mPdfPageCount = count;
                if (count > 0 && mPdfPage >= count) {
                    mPdfPage = count - 1;
                    renderPdfPage(mPdfPage);
                }
                updatePdfNav();
            });
        });

        final View scroll = overlay.findViewById(R.id.clipboard_zoom_scroll);
        final View image = overlay.findViewById(R.id.clipboard_zoom_image);
        final View textView = overlay.findViewById(R.id.clipboard_zoom_text);
        final View nav = overlay.findViewById(R.id.clipboard_pdf_nav); android.util.Log.d("PdfDiag", "nav=" + nav);
        if (scroll != null) {
            scroll.setVisibility(View.GONE);
        }
        if (image != null) {
            image.setVisibility(View.GONE);
        }
        if (textView != null) {
            textView.setVisibility(View.GONE);
        }
        if (nav != null) {
            nav.setVisibility(View.VISIBLE); android.util.Log.d("PdfDiag", "nav set VISIBLE, parent=" + nav.getParent() + ", w=" + nav.getWidth() + ", h=" + nav.getHeight());
        }

        final WebView webView = obtainZoomWebView((ViewGroup) overlay);
        if (nav != null) {
            nav.post(() -> {
                setBottomInset(webView, nav.getHeight());
                nav.bringToFront();
            });
        }
        final WebSettings settings = webView.getSettings();
        settings.setAllowFileAccess(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setJavaScriptEnabled(false);
        webView.setBackgroundColor(Color.WHITE);
        webView.setVisibility(View.VISIBLE);

        final View prev = overlay.findViewById(R.id.clipboard_pdf_prev);
        final View next = overlay.findViewById(R.id.clipboard_pdf_next);
        if (prev != null) {
            prev.setOnClickListener(v -> renderPdfPage(mPdfPage - 1));
        }
        if (next != null) {
            next.setOnClickListener(v -> renderPdfPage(mPdfPage + 1));
        }
        updatePdfNav();
        renderPdfPage(mPdfPage);
    }

    /** Renders {@code page} off the main thread and shows only the newest request. */
    private void renderPdfPage(final int page) {
        final String uri = mPdfUri;
        if (uri == null) {
            return;
        }
        final int generation = ++mPdfGeneration;

        mPdfExecutor.execute(() -> {
            if (generation != mPdfGeneration) {
                return;
            }
            int count = mPdfPageCount;
            if (count <= 0) {
                count = PdfUtils.getPageCount(mLatinIME, uri);
            }
            Bitmap bitmap = null;
            if (count > 0 && page >= 0 && page < count) {
                bitmap = PdfUtils.renderPage(mLatinIME, uri, page, 1080, 1800);
            }
            if (generation != mPdfGeneration) {
                if (bitmap != null) {
                    bitmap.recycle();
                }
                return;
            }
            final int pageCount = count;
            final File file = bitmap == null ? null
                    : PdfUtils.writePngToCache(mLatinIME, bitmap,
                            "clipboard_pdf_" + generation + ".png");
            if (bitmap != null) {
                bitmap.recycle();
            }
            mMainHandler.post(() -> {
                if (generation != mPdfGeneration) {
                    if (file != null) {
                        file.delete();
                    }
                    return;
                }
                if (pageCount <= 0 || file == null) {
                    Toast.makeText(mLatinIME, R.string.pdf_open_failed, Toast.LENGTH_SHORT).show();
                    return;
                }
                mPdfPageCount = pageCount;
                mPdfPage = Math.min(Math.max(page, 0), pageCount - 1);
                updatePdfNav();
                if (mPdfNoteId != -1) {
                    ClipboardNoteStore.getInstance(mLatinIME).updateLastPage(mPdfNoteId, mPdfPage);
                }
                final WebView webView = mZoomWebView;
                if (webView == null) {
                    file.delete();
                    return;
                }
                final String html = "<html><head><meta name=\"viewport\""
                        + " content=\"width=device-width, initial-scale=1\">"
                        + "<style>html,body{margin:0;padding:0;background:#fff;}"
                        + "img{width:100%;height:auto;display:block;}</style></head><body>"
                        + "<img src=\"" + file.getName() + "\"></body></html>";
                final String baseUrl = Uri.fromFile(file.getParentFile()) + "/";
                webView.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null);
                final File previous = mPdfPageFile;
                mPdfPageFile = file;
                if (previous != null && !previous.equals(file)) {
                    previous.delete();
                }
            });
        });
    }

    private void updatePdfNav() {
        if (mInputView == null) {
            return;
        }
        final View overlay = mInputView.findViewById(R.id.clipboard_zoom_overlay);
        if (overlay == null) {
            return;
        }
        final TextView pageView = overlay.findViewById(R.id.clipboard_pdf_page);
        if (pageView != null) {
            pageView.setText(mPdfPageCount > 0
                    ? mLatinIME.getString(R.string.pdf_page_format, mPdfPage + 1, mPdfPageCount)
                    : "\u2026");
        }
        final View prev = overlay.findViewById(R.id.clipboard_pdf_prev);
        if (prev != null) {
            prev.setEnabled(mPdfPageCount > 0 && mPdfPage > 0);
        }
        final View next = overlay.findViewById(R.id.clipboard_pdf_next);
        if (next != null) {
            next.setEnabled(mPdfPageCount > 0 && mPdfPage < mPdfPageCount - 1);
        }
    }

    /** Cancels pending renders and drops the temporary page image. */
    private void stopPdfReader() {
        mPdfGeneration++;
        mPdfUri = null;
        mPdfPage = 0;
        mPdfPageCount = 0;
        mPdfPageFile = null;
        if (mLatinIME != null) {
            final File[] files = mLatinIME.getCacheDir().listFiles(
                    (dir, name) -> name.startsWith("clipboard_pdf_"));
            if (files != null) {
                for (final File file : files) {
                    file.delete();
                }
            }
        }
    }

    /** Returns the zoom WebView, creating it on first use. It sits above the scroll view and
     *  below the close/menu buttons, and is kept clear of them. */
    private WebView obtainZoomWebView(final ViewGroup overlay) {
        if (mZoomWebView != null && mZoomWebView.getParent() == overlay) {
            return mZoomWebView;
        }
        destroyZoomWebView();
        final WebView webView = new WebView(mLatinIME.getApplicationContext());
        webView.setBackgroundColor(Color.TRANSPARENT);
        final float density = mLatinIME.getResources().getDisplayMetrics().density;
        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMarginEnd((int) (56 * density));
        overlay.addView(webView, Math.min(1, overlay.getChildCount()), lp);
        mZoomWebView = webView;
        return webView;
    }

    private static void setBottomInset(final WebView webView, final int inset) {
        final ViewGroup.LayoutParams params = webView.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            final ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            if (margins.bottomMargin != inset) {
                margins.bottomMargin = inset;
                webView.setLayoutParams(margins);
            }
        }
    }

    private void destroyZoomWebView() {
        final WebView webView = mZoomWebView;
        if (webView == null) {
            return;
        }
        mZoomWebView = null;
        final ViewParent parent = webView.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(webView);
        }
        webView.destroy();
    }

    private void hideZoomOverlay(final View overlay) {
        overlay.setVisibility(View.GONE);
        final View pdfNav = overlay.findViewById(R.id.clipboard_pdf_nav);
        if (pdfNav != null) {
            pdfNav.setVisibility(View.GONE);
        }
        stopPdfReader();
        destroyZoomWebView();
    }

    private void copyToClipboard(final String text) {
        try {
            final android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) mLatinIME.getSystemService(Context.CLIPBOARD_SERVICE);
            final android.content.ClipData clip = android.content.ClipData.newPlainText("Note", text);
            clipboard.setPrimaryClip(clip);
        } catch (Exception e) {
            Log.w(TAG, "Failed to copy to clipboard", e);
        }
    }

    public void hideClipboardView() {
        if (mInputView == null) {
            return;
        }
        final View panel = mInputView.findViewById(R.id.clipboard_panel);
        if (panel != null) {
            panel.setVisibility(View.GONE);
        }
        final View overlay = mInputView.findViewById(R.id.clipboard_zoom_overlay);
        if (overlay != null) {
            overlay.setVisibility(View.GONE);
            final View pdfNav = overlay.findViewById(R.id.clipboard_pdf_nav);
            if (pdfNav != null) {
                pdfNav.setVisibility(View.GONE);
            }
        }
        stopPdfReader();
        destroyZoomWebView();
    }

    public boolean isClipboardViewVisible() {
        if (mInputView == null) {
            return false;
        }
        final View panel = mInputView.findViewById(R.id.clipboard_panel);
        return panel != null && panel.getVisibility() == View.VISIBLE;
    }
}
