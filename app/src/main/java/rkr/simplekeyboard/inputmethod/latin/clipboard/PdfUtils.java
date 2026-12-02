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
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Renders PDF notes with the platform {@link PdfRenderer} for cards and the in-panel reader.
 */
public final class PdfUtils {
    private static final int MAX_CACHE_BYTES = 8 * 1024 * 1024;

    private static final LruCache<String, Bitmap> sCache = new LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        @Override
        protected int sizeOf(final String key, final Bitmap value) {
            return value.getByteCount();
        }
    };

    private PdfUtils() {
    }

    /**
     * Returns a downscaled first-page bitmap for the given content URI, or {@code null}.
     */
    public static Bitmap loadThumbnail(final Context context, final String uriString,
            final int maxWidth) {
        if (uriString == null || uriString.isEmpty() || maxWidth <= 0) {
            return null;
        }
        final String key = uriString + "@" + maxWidth;
        final Bitmap cached = sCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        final Bitmap bitmap = renderPage(context, uriString, 0, maxWidth, 1000);
        if (bitmap != null) {
            sCache.put(key, bitmap);
        }
        return bitmap;
    }

    /**
     * Returns the number of pages, or {@code -1} when the document cannot be opened.
     */
    public static int getPageCount(final Context context, final String uriString) {
        if (uriString == null || uriString.isEmpty()) {
            return -1;
        }
        ParcelFileDescriptor descriptor = null;
        PdfRenderer renderer = null;
        try {
            descriptor = context.getContentResolver()
                    .openFileDescriptor(Uri.parse(uriString), "r");
            if (descriptor == null) {
                return -1;
            }
            renderer = new PdfRenderer(descriptor);
            return renderer.getPageCount();
        } catch (final IOException | SecurityException | IllegalStateException
                | IllegalArgumentException e) {
            return -1;
        } finally {
            closeQuietly(renderer);
            closeQuietly(descriptor);
        }
    }

    /**
     * Renders one page with a white background, fitting it inside the given bounds.
     * Returns {@code null} when the page cannot be rendered.
     */
    public static Bitmap renderPage(final Context context, final String uriString,
            final int pageIndex, final int maxWidth, final int maxHeight) {
        if (uriString == null || uriString.isEmpty() || maxWidth <= 0 || maxHeight <= 0) {
            return null;
        }
        ParcelFileDescriptor descriptor = null;
        PdfRenderer renderer = null;
        PdfRenderer.Page page = null;
        try {
            descriptor = context.getContentResolver()
                    .openFileDescriptor(Uri.parse(uriString), "r");
            if (descriptor == null) {
                return null;
            }
            renderer = new PdfRenderer(descriptor);
            if (pageIndex < 0 || pageIndex >= renderer.getPageCount()) {
                return null;
            }
            page = renderer.openPage(pageIndex);
            final int pageWidth = page.getWidth();
            final int pageHeight = page.getHeight();
            if (pageWidth <= 0 || pageHeight <= 0) {
                return null;
            }

            int width = maxWidth;
            int height = Math.round((float) pageHeight * width / pageWidth);
            if (height > maxHeight) {
                height = maxHeight;
                width = Math.round((float) pageWidth * height / pageHeight);
            }
            if (width <= 0 || height <= 0) {
                return null;
            }

            final Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.WHITE);
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return bitmap;
        } catch (final IOException | SecurityException | IllegalStateException
                | IllegalArgumentException | OutOfMemoryError e) {
            return null;
        } finally {
            closeQuietly(page);
            closeQuietly(renderer);
            closeQuietly(descriptor);
        }
    }

    /**
     * Writes a rendered page as a PNG in the app cache and returns the file, or {@code null}.
     */
    public static File writePngToCache(final Context context, final Bitmap bitmap,
            final String fileName) {
        if (bitmap == null) {
            return null;
        }
        final File file = new File(context.getCacheDir(), fileName);
        try (FileOutputStream out = new FileOutputStream(file)) {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                return null;
            }
            return file;
        } catch (final IOException e) {
            return null;
        }
    }

    private static void closeQuietly(final AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (final Exception e) {
            // Nothing useful to do while releasing a renderer.
        }
    }
}
