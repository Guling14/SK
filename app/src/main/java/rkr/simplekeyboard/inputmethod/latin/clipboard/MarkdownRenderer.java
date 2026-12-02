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
import android.text.method.LinkMovementMethod;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

/**
 * Renders Markdown. The full renderer is a small JavaScript parser shipped as an asset
 * ({@code assets/markdown/markdown.html}) and shown in a WebView; a plain-text approximation is
 * used for grid cards.
 */
public final class MarkdownRenderer {
    private static final String PAGE_URL = "file:///android_asset/markdown/markdown.html";

    private MarkdownRenderer() {}

    /**
     * Renders Markdown to plain text for a TextView (grid card).
     * This is a simplified version: it strips the markup instead of styling it.
     */
    public static CharSequence renderToSpanned(final String markdown) {
        if (markdown == null || markdown.trim().isEmpty()) {
            return "";
        }
        return markdown
                .replaceAll("(?s)```.*?```", "")  // Code blocks (before inline code)
                .replaceAll("(?m)^#{1,6}\\s+", "")  // Header markers
                .replaceAll("!\\[([^\\]]*)\\]\\([^)]+\\)", "[image]")  // Images (before links)
                .replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)", "$1")  // Links
                .replaceAll("\\*\\*(.+?)\\*\\*", "$1")  // Bold
                .replaceAll("(?<![\\w])__(.+?)__(?![\\w])", "$1")
                .replaceAll("\\*(?![\\s*])(.+?)(?<![\\s*])\\*", "$1")  // Italic
                .replaceAll("(?<![\\w])_(?![\\s_])(.+?)(?<![\\s_])_(?![\\w])", "$1")
                .replaceAll("~~(.+?)~~", "$1")  // Strikethrough
                .replaceAll("`([^`]+)`", "$1")  // Inline code
                .replaceAll("(?m)^[ \t]*[-*+][ \t]+", "\u2022 ")  // Bullet items
                .replaceAll("(?m)^>[ \t]?", "")  // Blockquotes
                .replaceAll("(?m)^[ \t]*([-*_])([ \t]*\\1){2,}[ \t]*(\n|$)", "")  // Horizontal rules
                .replaceAll("(?m)^[ \t]*\\|?[ \t]*:?-+:?[ \t]*(\\|[ \t]*:?-+:?[ \t]*)+\\|?[ \t]*(\n|$)", "")  // Table separator rows
                .replaceAll("(?m)^[ \t]*\\|[ \t]*", "")  // Leading table pipe
                .replaceAll("(?m)[ \t]*\\|[ \t]*$", "")  // Trailing table pipe
                .replaceAll("[ \t]*\\|[ \t]*", " | ")  // Table cells
                .trim();
    }

    /**
     * Renders Markdown in a WebView for the zoom overlay / editor preview.
     *
     * <p>The page needs no file access of its own, and all link navigation inside it is
     * blocked, so the WebView can never be navigated away from the rendered note.</p>
     */
    public static void renderToWebView(final Context context, final WebView webView,
            final String markdown) {
        final WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowContentAccess(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);

        final String text = markdown == null ? "" : markdown;
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(final WebView view, final String url) {
                view.evaluateJavascript("renderMarkdown(" + RenderUtils.escapeForJs(text) + ");",
                        null);
            }

            @Override
            public boolean shouldOverrideUrlLoading(final WebView view,
                    final WebResourceRequest request) {
                return true; // links are display-only inside the keyboard
            }
        });

        webView.loadUrl(PAGE_URL);
    }

    /**
     * Configures a TextView to display rendered Markdown (zoom overlay alternative).
     */
    public static void setMarkdownText(final TextView textView, final String markdown) {
        if (markdown == null) {
            textView.setText("");
            return;
        }
        textView.setText(renderToSpanned(markdown));
        textView.setMovementMethod(LinkMovementMethod.getInstance());
    }
}
