package rkr.simplekeyboard.inputmethod.latin;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.util.Log;

public class ClipboardController {
    private static final String TAG = "ClipboardController";
    private final ClipboardManager mClipboardManager;

    public ClipboardController(Context context) {
        mClipboardManager = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
    }

    public void showClipboard() {
        if (mClipboardManager.hasPrimaryClip()) {
            ClipData clipData = mClipboardManager.getPrimaryClip();
            // TODO: Display UI for clipData
            Log.d(TAG, "Clipboard content: " + clipData.getItemAt(0).getText());
        }
    }
}
