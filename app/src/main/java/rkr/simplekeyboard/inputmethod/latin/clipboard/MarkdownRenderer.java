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
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.util.Log;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Renders Markdown. Uses WebView with a simple markdown renderer for now.
 * When commonmark-java is available, it will be used for native Spannable rendering.
 */
public final class MarkdownRenderer {
    private static final String TAG = MarkdownRenderer.class.getSimpleName();

    // Cache for rendered bitmaps: key = "markdown@WxH"
    private static final LruCache<String, Bitmap> sBitmapCache = new LruCache<String, Bitmap>(2 * 1024 * 1024) {
        @Override
        protected int sizeOf(final String key, final Bitmap value) {
            return value.getByteCount();
        }
    };

    // Simple HTML template for Markdown rendering via WebView
    private static final String MARKDOWN_HTML_TEMPLATE =
            "<!DOCTYPE html>\n" +
            "<html>\n" +
            "<head>\n" +
            "    <meta charset=\"utf-8\">\n" +
            "    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, user-scalable=no\">\n" +
            "    <style>\n" +
            "        body { margin: 0; padding: 8px; background: transparent; font-family: sans-serif; font-size: 16px; line-height: 1.5; color: #212121; }\n" +
            "        h1 { font-size: 1.8em; font-weight: bold; margin: 0.5em 0; }\n" +
            "        h2 { font-size: 1.5em; font-weight: bold; margin: 0.5em 0; }\n" +
            "        h3 { font-size: 1.3em; font-weight: bold; margin: 0.5em 0; }\n" +
            "        p { margin: 0.5em 0; }\n" +
            "        strong, b { font-weight: bold; }\n" +
            "        em, i { font-style: italic; }\n" +
            "        code { font-family: monospace; background: #f5f5f5; padding: 0.1em 0.3em; border-radius: 3px; }\n" +
            "        pre { background: #f5f5f5; padding: 8px; border-radius: 4px; overflow-x: auto; }\n" +
            "        pre code { background: transparent; padding: 0; }\n" +
            "        ul, ol { margin: 0.5em 0; padding-left: 2em; }\n" +
            "        li { margin: 0.2em 0; }\n" +
            "        blockquote { border-left: 3px solid #ccc; margin: 0.5em 0; padding-left: 1em; color: #666; }\n" +
            "        table { border-collapse: collapse; width: 100%; margin: 0.5em 0; font-size: 0.9em; }\n" +
            "        th, td { border: 1px solid #ddd; padding: 6px 8px; text-align: left; }\n" +
            "        th { background: #f5f5f5; font-weight: bold; }\n" +
            "        hr { border: none; border-top: 1px solid #ddd; margin: 1em 0; }\n" +
            "        del { text-decoration: line-through; color: #999; }\n" +
            "    </style>\n" +
            "</head>\n" +
            "<body>\n" +
            "    <div id=\"output\"></div>\n" +
            "    <script>\n" +
            "        // Simple markdown parser (subset)\n" +
            "        function parseMarkdown(md) {\n" +
            "            if (!md) return '';\n" +
            "            let html = md\n" +
            "                .replace(/&/g, '&amp;')\n" +
            "                .replace(/</g, '&lt;')\n" +
            "                .replace(/>/g, '&gt;');\n" +
            "            // Headers\n" +
            "            html = html.replace(/^### (.*$)/gim, '<h3>$1</h3>');\n" +
            "            html = html.replace(/^## (.*$)/gim, '<h2>$1</h2>');\n" +
            "            html = html.replace(/^# (.*$)/gim, '<h1>$1</h1>');\n" +
            "            // Bold\n" +
            "            html = html.replace(/\\*\\*(.*?)\\*\\*/g, '<strong>$1</strong>');\n" +
            "            html = html.replace(/__(.*?)__/g, '<strong>$1</strong>');\n" +
            "            // Italic\n" +
            "            html = html.replace(/\\*(.*?)\\*/g, '<em>$1</em>');\n" +
            "            html = html.replace(/_(.*?)_/g, '<em>$1</em>');\n" +
            "            // Strikethrough\n" +
            "            html = html.replace(/~~(.*?)~~/g, '<del>$1</del>');\n" +
            "            // Inline code\n" +
            "            html = html.replace(/`([^`]+)`/g, '<code>$1</code>');\n" +
            "            // Code blocks\n" +
            "            html = html.replace(/```([\\s\\S]*?)```/g, '<pre><code>$1</code></pre>');\n" +
            "            // Links\n" +
            "            html = html.replace(/\\[([^\\]]+)\\]\\(([^)]+)\\)/g, '<a href=\"$2\">$1</a>');\n" +
            "            // Images\n" +
            "            html = html.replace(/!\\[([^\\]]*)\\]\\(([^)]+)\\)/g, '<img src=\"$2\" alt=\"$1\" style=\"max-width:100%;height:auto;\">');\n" +
            "            // Horizontal rule\n" +
            "            html = html.replace(/^---$/gim, '<hr>');\n" +
            "            html = html.replace(/^\\*\\*\\*$/gim, '<hr>');\n" +
            "            // Blockquotes\n" +
            "            html = html.replace(/^> (.*$)/gim, '<blockquote>$1</blockquote>');\n" +
            "            // Lists (simplified)\n" +
            "            html = html.replace(/^\\- (.*$)/gim, '<li>$1</li>');\n" +
            "            html = html.replace(/(<li>.*<\\/li>)/gs, '<ul>$1</ul>');\n" +
            "            html = html.replace(/^\\d+\\. (.*$)/gim, '<li>$1</li>');\n" +
            "            // Tables (very basic)\n" +
            "            html = html.replace(/^\\|(.*)\\|$/gm, function(match) {\n" +
            "                return '<tr>' + match.split('|').slice(1, -1).map(c => '<td>' + c.trim() + '</td>').join('') + '</tr>';\n" +
            "            });\n" +
            "            // Wrap table rows\n" +
            "            if (html.includes('<tr>')) {\n" +
            "                html = html.replace(/(<tr>.*<\\/tr>)/gs, '<table>$1</table>');\n" +
            "            }\n" +
            "            // Paragraphs\n" +
            "            html = html.replace(/^([^<].*)$/gm, '<p>$1</p>');\n" +
            "            // Clean up empty paragraphs\n" +
            "            html = html.replace(/<p>\\s*<\\/p>/g, '');\n" +
            "            return html;\n" +
            "        }\n" +
            "        function renderMarkdown(md) {\n" +
            "            document.getElementById('output').innerHTML = parseMarkdown(md);\n" +
            "        }\n" +
            "    </script>\n" +
            "</body>\n" +
            "</html>";

    private MarkdownRenderer() {}

    /**
     * Renders Markdown to a Spannable for TextView (grid).
     * This is a simplified version - for full rendering, use commonmark-java.
     */
    public static CharSequence renderToSpanned(String markdown) {
        if (markdown == null || markdown.trim().isEmpty()) {
            return "";
        }
        // Simple conversion for TextView display
        String text = markdown
                .replaceAll("(?m)^#{1,6}\\s+", "")  // Remove header markers
                .replaceAll("\\*\\*(.*?)\\*\\*", "$1")  // Bold
                .replaceAll("__(.*?)__", "$1")
                .replaceAll("\\*(.*?)\\*", "$1")  // Italic
                .replaceAll("_(.*?)_", "$1")
                .replaceAll("~~(.*?)~~", "$1")  // Strikethrough
                .replaceAll("`([^`]+)`", "$1")  // Inline code
                .replaceAll("```[\\s\\S]*?```", "")  // Code blocks
                .replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)", "$1")  // Links
                .replaceAll("!\\[[^\\]]*\\]\\([^)]+\\)", "[image]")  // Images
                .replaceAll("(?m)^[-*+]\\s+", "• ")  // List items
                .replaceAll("(?m)^\\d+\\.\\s+", "")  // Numbered lists
                .replaceAll("(?m)^>\\s+", "")  // Blockquotes
                .replaceAll("(?m)^---+$", "")  // Horizontal rules
                .replaceAll("\\|", " | ")  // Table separators
                .trim();
        return text;
    }

    /**
     * Renders Markdown to a bitmap for grid thumbnail.
     */
    public static Bitmap renderToBitmap(final Context context, final String markdown, final int width, final int height) {
        if (markdown == null || markdown.trim().isEmpty()) {
            return null;
        }
        final String key = markdown + "@" + width + "x" + height;
        final Bitmap cached = sBitmapCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        final WebView webView = new WebView(context.getApplicationContext());
        webView.setLayoutParams(new ViewGroup.LayoutParams(width, height));
        webView.setBackgroundColor(0xFFFFFFFF);
        webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null);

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
                final String js = "javascript:renderMarkdown(" + escapeForJs(markdown) + ");";
                view.evaluateJavascript(js, value -> {
                    view.postDelayed(() -> {
                        try {
                            final Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                            final Canvas canvas = new Canvas(bitmap);
                            view.draw(canvas);
                            result[0] = bitmap;
                            sBitmapCache.put(key, bitmap);
                        } catch (Exception e) {
                            Log.w(TAG, "Failed to capture Markdown bitmap", e);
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

        webView.loadDataWithBaseURL(null, MARKDOWN_HTML_TEMPLATE, "text/html", "utf-8", null);

        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                Log.w(TAG, "Markdown render timeout");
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
     * Renders Markdown in a WebView for zoom overlay.
     */
    public static void renderToWebView(final Context context, final WebView webView, final String markdown) {
        if (markdown == null || markdown.trim().isEmpty()) {
            webView.loadDataWithBaseURL(null, buildErrorHtml(markdown), "text/html", "utf-8", null);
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
                final String js = "javascript:renderMarkdown(" + escapeForJs(markdown) + ");";
                view.evaluateJavascript(js, null);
            }
        });

        webView.loadDataWithBaseURL(null, MARKDOWN_HTML_TEMPLATE, "text/html", "utf-8", null);
    }

    /**
     * Configures a TextView to display rendered Markdown (for zoom overlay alternative).
     * Uses simple Spannable conversion.
     */
    public static void setMarkdownText(TextView textView, String markdown) {
        if (markdown == null) {
            textView.setText("");
            return;
        }
        textView.setText(renderToSpanned(markdown));
        textView.setMovementMethod(LinkMovementMethod.getInstance());
    }

    private static String buildErrorHtml(String markdown) {
        return "<!DOCTYPE html>\n" +
                "<html>\n" +
                "<head>\n" +
                "    <meta charset=\"utf-8\">\n" +
                "    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, user-scalable=no\">\n" +
                "    <style>\n" +
                "        body { margin: 0; padding: 16px; background: #fff; font-family: monospace; font-size: 16px; color: #212121; white-space: pre-wrap; }\n" +
                "    </style>\n" +
                "</head>\n" +
                "<body>" + escapeHtml(markdown) + "</body>\n" +
                "</html>";
    }

    private static String escapeForJs(String s) {
        if (s == null) return "\"\"";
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

    public static void clearCache() {
        sBitmapCache.evictAll();
    }
}