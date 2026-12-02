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
import android.util.Log;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Renders LaTeX using KaTeX via WebView. Provides bitmap rendering for grid thumbnails
 * and live WebView rendering for zoom overlay.
 */
public final class LatexRenderer {
    private static final String TAG = LatexRenderer.class.getSimpleName();

    // Cache for rendered bitmaps: key = "latex@WxH"
    private static final LruCache<String, Bitmap> sBitmapCache = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override
        protected int sizeOf(final String key, final Bitmap value) {
            return value.getByteCount();
        }
    };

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
            "    <script src=\"file:///android_asset/katex/contrib/auto-render.min.js\"></script>\n" +
            "    <script>\n" +
            "        function renderLatex(latex, displayMode) {\n" +
            "            const output = document.getElementById('output');\n" +
            "            output.innerHTML = '';\n" +
            "            try {\n" +
            "                if (displayMode) {\n" +
            "                    katex.render(latex, output, { displayMode: true, throwOnError: false });\n" +
            "                } else {\n" +
            "                    katex.render(latex, output, { displayMode: false, throwOnError: false });\n" +
            "                }\n" +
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
     * Renders LaTeX to a bitmap for grid thumbnail.
     * @param context Application context
     * @param latex LaTeX source string
     * @param width Target width in pixels
     * @param height Target height in pixels
     * @return Rendered bitmap, or null if rendering fails
     */
    public static Bitmap renderToBitmap(final Context context, final String latex, final int width, final int height) {
        if (latex == null || latex.trim().isEmpty()) {
            return null;
        }
        final String key = latex + "@" + width + "x" + height;
        final Bitmap cached = sBitmapCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        // Render synchronously using a WebView
        final WebView webView = new WebView(context.getApplicationContext());
        webView.setLayoutParams(new ViewGroup.LayoutParams(width, height));
        webView.setBackgroundColor(0xFFFFFFFF);
        webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null); // Required for drawing to bitmap

        final WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);

        final CountDownLatch latch = new CountDownLatch(1);
        final Bitmap[] result = new Bitmap[1];
        final boolean[] hasError = { false };

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                // Inject LaTeX and render
                final String js = "javascript:renderLatex(" + escapeForJs(latex) + ", " + (latex.contains("\\\\") || latex.contains("$$") || latex.contains("\\begin") || latex.contains("\\frac") || latex.contains("\\int") || latex.contains("\\sum") || latex.contains("\\prod") || latex.contains("\\lim") || latex.contains("\\sqrt") || latex.contains("\\matrix") || latex.contains("\\array") || latex.contains("\\align")) + ");";
                view.evaluateJavascript(js, value -> {
                    // Wait a bit for rendering
                    view.postDelayed(() -> {
                        try {
                            final Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                            final Canvas canvas = new Canvas(bitmap);
                            view.draw(canvas);
                            result[0] = bitmap;
                            sBitmapCache.put(key, bitmap);
                        } catch (Exception e) {
                            Log.w(TAG, "Failed to capture LaTeX bitmap", e);
                            hasError[0] = true;
                        } finally {
                            latch.countDown();
                        }
                    }, 200);
                });
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                Log.w(TAG, "WebView error: " + description);
                hasError[0] = true;
                latch.countDown();
            }
        });

        webView.loadDataWithBaseURL("file:///android_asset/", KATEX_HTML_TEMPLATE, "text/html", "utf-8", null);

        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                Log.w(TAG, "LaTeX render timeout");
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            webView.destroy();
        }

        return hasError[0] ? null : result[0];
    }

    /**
     * Renders LaTeX in a WebView for zoom overlay (live, interactive).
     * @param context Application context
     * @param webView WebView to render into (should be pre-configured)
     * @param latex LaTeX source string
     */
    public static void renderToWebView(final Context context, final WebView webView, final String latex) {
        if (latex == null || latex.trim().isEmpty()) {
            webView.loadDataWithBaseURL("file:///android_asset/", buildErrorHtml(latex), "text/html", "utf-8", null);
            return;
        }

        final WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                final boolean isDisplay = latex.contains("\\\\") || latex.contains("$$") || latex.contains("\\begin") || latex.contains("\\frac") || latex.contains("\\int") || latex.contains("\\sum") || latex.contains("\\prod") || latex.contains("\\lim") || latex.contains("\\sqrt") || latex.contains("\\matrix") || latex.contains("\\array") || latex.contains("\\align");
                final String js = "javascript:renderLatex(" + escapeForJs(latex) + ", " + isDisplay + ");";
                view.evaluateJavascript(js, null);
            }
        });

        webView.loadDataWithBaseURL("file:///android_asset/", KATEX_HTML_TEMPLATE, "text/html", "utf-8", null);
    }

    /**
     * Builds HTML for displaying LaTeX source when rendering fails.
     */
    private static String buildErrorHtml(String latex) {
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
                "    <div class=\"error\">" + escapeHtml(latex) + "</div>\n" +
                "</body>\n" +
                "</html>";
    }

    private static String escapeForJs(String s) {
        if (s == null) return "\"\"";
        // Escape for JavaScript string literal
        StringBuilder sb = new StringBuilder();
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /**
     * Clears the bitmap cache (e.g., on low memory).
     */
    public static void clearCache() {
        sBitmapCache.evictAll();
    }
}