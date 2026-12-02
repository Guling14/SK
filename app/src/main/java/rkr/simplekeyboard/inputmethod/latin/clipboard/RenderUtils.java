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

/** Small helpers shared by {@link LatexRenderer} and {@link MarkdownRenderer}. */
final class RenderUtils {
    private static final String[] DISPLAY_MATH_MARKERS = {
            "\\\\", "$$", "\\begin", "\\frac", "\\int", "\\sum", "\\prod", "\\lim", "\\sqrt",
            "\\matrix", "\\array", "\\align"
    };

    private RenderUtils() {
    }

    /** Returns {@code s} as a double-quoted JavaScript string literal. */
    static String escapeForJs(final String s) {
        if (s == null) {
            return "\"\"";
        }
        final StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20 || c == '\u2028' || c == '\u2029') {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    static String escapeHtml(final String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** Heuristic: should this LaTeX be typeset in display (block) mode? */
    static boolean isDisplayMath(final String latex) {
        for (final String marker : DISPLAY_MATH_MARKERS) {
            if (latex.contains(marker)) {
                return true;
            }
        }
        return false;
    }
}
