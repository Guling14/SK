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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import android.view.View;
import android.view.View.MeasureSpec;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Renders LaTeX using KaTeX via WebView. Provides asynchronous bitmap rendering for grid
 * thumbnails and live WebView rendering for the zoom overlay.
 */
public final class LatexRenderer {
    private static final String TAG = LatexRenderer.class.getSimpleName();
    private static final long RENDER_TIMEOUT_MS = 5000;
    private static final long CAPTURE_DELAY_MS = 250;
    private static final int MAX_REMEMBERED_FAILURES = 64;

    /** Receives the result of {@link #renderToBitmapAsync}. Always called on the main thread. */
    public interface BitmapCallback {
        /** @param bitmap the rendered image, or {@code null} if rendering failed. */
        void onBitmap(Bitmap bitmap);
    }

    private static final Handler sMainHandler = new Handler(Looper.getMainLooper());

    // Cache for rendered bitmaps: key = "latex@WxH"
    private static final LruCache<String, Bitmap> sBitmapCache =
            new LruCache<String, Bitmap>(4 * 1024 * 1024) {
                @Override
                protected int sizeOf(final String key, final Bitmap value) {
                    return value.getByteCount();
                }
            };

    // Keys that failed to render, so reopening the panel does not retry them every time.
    private static final Set<String> sFailedKeys = new HashSet<>();

    // Only one off-screen WebView renders at a time. Touched on the main thread only.
    private static final ArrayDeque<RenderTask> sQueue = new ArrayDeque<>();
    private static boolean sBusy;

    // HTML template with KaTeX (loads from local assets)
    private static final String KATEX_HTML_TEMPLATE =
            "<!DOCTYPE html>\n" +
            "<html>\n" +
            "<head>\n" +
            "    <meta charset=\"utf-8\">\n" +
            "    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, user-scalable=no\">\n" +
            "    <link rel=\"stylesheet\" href=\"file:///android_asset/katex/katex.min.css\">\n" +
            "    <style>\n" +
            "        body { margin: 0; padding: 8px; background: transparent; font-size: 18px; }\n" +
            "        .katex { font-size: 1.2em; }\n" +
            "        .katex-display { overflow-x: auto; overflow-y: hidden; }\n" +
            "        .error { color: #d32f2f; font-family: monospace; font-size: 14px; padding: 8px; }\n" +
            "    </style>\n" +
            "</head>\n" +
            "<body>\n" +
            "    <div id=\"output\"></div>\n" +
            "    <script src=\"file:///android_asset/katex/katex.min.js\"></script>\n" +
            "    <script>\n" +
            "        function renderLatex(latex, displayMode) {\n" +
            "            const output = document.getElementById('output');\n" +
            "            output.innerHTML = '';\n" +
            "            try {\n" +
            "                katex.render(latex, output, { displayMode: !!displayMode, throwOnError: false });\n" +
            "            } catch (e) {\n" +
            "                output.innerHTML = '<div class=\"error\">' + escapeHtml(latex) + '</div>';\n" +
            "            }\n" +
            "        }\n" +
            "        function escapeHtml(text) {\n" +
            "            return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');\n" +
            "        }\n" +
            "    </script>\n" +
            "</body>\n" +
            "</html>";

    private LatexRenderer() {}

    /**
     * Renders LaTeX to a bitmap for a grid thumbnail without blocking the caller.
     *
     * <p>WebView callbacks run on the main thread, so this must never wait for the result on
     * that thread. The callback is invoked on the main thread, either immediately (cache hit or
     * invalid input) or once rendering finishes, with {@code null} if it failed.</p>
     */
    public static void renderToBitmapAsync(final Context context, final String latex,
            final int width, final int height, final BitmapCallback callback) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            sMainHandler.post(() -> renderToBitmapAsync(context, latex, width, height, callback));
            return;
        }
        if (latex == null || latex.trim().isEmpty() || width <= 0 || height <= 0) {
            callback.onBitmap(null);
            return;
        }
        final String key = latex + "@" + width + "x" + height;
        final Bitmap cached = sBitmapCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            callback.onBitmap(cached);
            return;
        }
        if (sFailedKeys.contains(key)) {
            callback.onBitmap(null);
            return;
        }
        sQueue.add(new RenderTask(context.getApplicationContext(), latex, width, height, key,
                callback));
        pumpQueue();
    }

    private static void pumpQueue() {
        if (sBusy) {
            return;
        }
        final RenderTask task = sQueue.poll();
        if (task == null) {
            return;
        }
        sBusy = true;
        task.start();
    }

    private static void onTaskDone() {
        sBusy = false;
        pumpQueue();
    }

    /** Renders one LaTeX string in an off-screen WebView and captures it into a bitmap. */
    private static final class RenderTask {
        private final Context mContext;
        private final String mLatex;
        private final int mWidth;
        private final int mHeight;
        private final String mKey;
        private final BitmapCallback mCallback;
        private final Runnable mTimeout = () -> finish(null);
        private WebView mWebView;
        private boolean mFinished;

        RenderTask(final Context context, final String latex, final int width, final int height,
                final String key, final BitmapCallback callback) {
            mContext = context;
            mLatex = latex;
            mWidth = width;
            mHeight = height;
            mKey = key;
            mCallback = callback;
        }

        void start() {
            try {
                mWebView = new WebView(mContext);
            } catch (final RuntimeException e) {
                // e.g. no WebView implementation installed
                Log.w(TAG, "Cannot create WebView", e);
                finish(null);
                return;
            }
            mWebView.setBackgroundColor(0xFFFFFFFF);
            mWebView.setLayerType(View.LAYER_TYPE_SOFTWARE, null); // Required for drawing to bitmap
            configure(mWebView.getSettings());
            mWebView.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageFinished(final WebView view, final String url) {
                    if (mFinished) {
                        return;
                    }
                    final String js = "renderLatex(" + RenderUtils.escapeForJs(mLatex) + ", "
                            + RenderUtils.isDisplayMath(mLatex) + ");";
                    view.evaluateJavascript(js,
                            value -> sMainHandler.postDelayed(RenderTask.this::capture,
                                    CAPTURE_DELAY_MS));
                }

                @Override
                public void onReceivedError(final WebView view, final int errorCode,
                        final String description, final String failingUrl) {
                    Log.w(TAG, "WebView error: " + description);
                    finish(null);
                }
            });
            sMainHandler.postDelayed(mTimeout, RENDER_TIMEOUT_MS);
            mWebView.loadDataWithBaseURL("file:///android_asset/", KATEX_HTML_TEMPLATE,
                    "text/html", "utf-8", null);
        }

        private void capture() {
            if (mFinished) {
                return;
            }
            Bitmap bitmap = null;
            try {
                mWebView.measure(MeasureSpec.makeMeasureSpec(mWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(mHeight, MeasureSpec.EXACTLY));
                mWebView.layout(0, 0, mWidth, mHeight);
                bitmap = Bitmap.createBitmap(mWidth, mHeight, Bitmap.Config.ARGB_8888);
                mWebView.draw(new Canvas(bitmap));
                if (isBlank(bitmap)) {
                    // A detached WebView may draw nothing; let the caller fall back to text.
                    Log.w(TAG, "Captured LaTeX bitmap is blank");
                    bitmap = null;
                }
            } catch (final RuntimeException | OutOfMemoryError e) {
                Log.w(TAG, "Failed to capture LaTeX bitmap", e);
                bitmap = null;
            }
            finish(bitmap);
        }

        private void finish(final Bitmap bitmap) {
            if (mFinished) {
                return;
            }
            mFinished = true;
            sMainHandler.removeCallbacks(mTimeout);
            if (bitmap != null) {
                sBitmapCache.put(mKey, bitmap);
            } else {
                if (sFailedKeys.size() >= MAX_REMEMBERED_FAILURES) {
                    sFailedKeys.clear();
                }
                sFailedKeys.add(mKey);
            }
            if (mWebView != null) {
                mWebView.stopLoading();
                mWebView.destroy();
                mWebView = null;
            }
            try {
                mCallback.onBitmap(bitmap);
            } finally {
                onTaskDone();
            }
        }
    }

    /** True if a coarse sample of the bitmap is entirely white or fully transparent. */
    private static boolean isBlank(final Bitmap bitmap) {
        final int stepX = Math.max(1, bitmap.getWidth() / 24);
        final int stepY = Math.max(1, bitmap.getHeight() / 12);
        for (int y = 0; y < bitmap.getHeight(); y += stepY) {
            for (int x = 0; x < bitmap.getWidth(); x += stepX) {
                final int pixel = bitmap.getPixel(x, y);
                if (pixel != 0xFFFFFFFF && (pixel >>> 24) != 0) {
                    return false;
                }
            }
        }
        return true;
    }

    // KaTeX output is escaped by KaTeX itself (trust is off), and the page loads KaTeX's
    // stylesheet/fonts from file:///android_asset, so the file-URL access flags are kept here.
    private static void configure(final WebSettings settings) {
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
    }

    /**
     * Renders LaTeX in a WebView for the zoom overlay / editor preview (live, interactive).
     * @param context Application context
     * @param webView WebView to render into
     * @param latex LaTeX source string
     */
    public static void renderToWebView(final Context context, final WebView webView,
            final String latex) {
        if (latex == null || latex.trim().isEmpty()) {
            webView.loadDataWithBaseURL("file:///android_asset/", buildErrorHtml(latex),
                    "text/html", "utf-8", null);
            return;
        }

        configure(webView.getSettings());
        webView.getSettings().setBuiltInZoomControls(true);
        webView.getSettings().setDisplayZoomControls(false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(final WebView view, final String url) {
                final String js = "renderLatex(" + RenderUtils.escapeForJs(latex) + ", "
                        + RenderUtils.isDisplayMath(latex) + ");";
                view.evaluateJavascript(js, null);
            }
        });

        webView.loadDataWithBaseURL("file:///android_asset/", KATEX_HTML_TEMPLATE, "text/html",
                "utf-8", null);
    }

    /** Builds HTML for displaying LaTeX source when there is nothing to render. */
    private static String buildErrorHtml(final String latex) {
        return "<!DOCTYPE html>\n" +
                "<html>\n" +
                "<head>\n" +
                "    <meta charset=\"utf-8\">\n" +
                "    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, user-scalable=no\">\n" +
                "    <style>\n" +
                "        body { margin: 0; padding: 16px; background: #fff; font-family: monospace; font-size: 16px; color: #d32f2f; }\n" +
                "        .error { white-space: pre-wrap; word-break: break-word; }\n" +
                "    </style>\n" +
                "</head>\n" +
                "<body>\n" +
                "    <div class=\"error\">" + RenderUtils.escapeHtml(latex) + "</div>\n" +
                "</body>\n" +
                "</html>";
    }

    /** Clears the bitmap cache (e.g., on low memory). */
    public static void clearCache() {
        sBitmapCache.evictAll();
        sFailedKeys.clear();
    }
}
