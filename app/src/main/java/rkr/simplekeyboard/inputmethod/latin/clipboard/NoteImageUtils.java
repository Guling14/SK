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
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.LruCache;

import java.io.InputStream;

/**
 * Decodes clipboard note photos into small bitmaps for the list and the zoom view.
 */
public final class NoteImageUtils {
    private static final int MAX_CACHE_BYTES = 8 * 1024 * 1024;

    private static final LruCache<String, Bitmap> sCache = new LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        @Override
        protected int sizeOf(final String key, final Bitmap value) {
            return value.getByteCount();
        }
    };

    private NoteImageUtils() {
    }

    /**
     * Returns a downscaled bitmap for the given content URI, or {@code null} if it cannot be read.
     */
    public static Bitmap loadThumbnail(final Context context, final String uriString,
            final int maxSize) {
        if (uriString == null || uriString.isEmpty()) {
            return null;
        }
        final String key = uriString + "@" + maxSize;
        final Bitmap cached = sCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        final Uri uri = Uri.parse(uriString);
        final BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            if (stream == null) {
                return null;
            }
            BitmapFactory.decodeStream(stream, null, bounds);
        } catch (final Exception e) {
            return null;
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }

        final BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSize);
        Bitmap bitmap = null;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            if (stream != null) {
                bitmap = BitmapFactory.decodeStream(stream, null, options);
            }
        } catch (final Exception e) {
            return null;
        }
        if (bitmap != null) {
            sCache.put(key, bitmap);
        }
        return bitmap;
    }

    private static int sampleSize(final int width, final int height, final int maxSize) {
        int sample = 1;
        while (width / sample > maxSize || height / sample > maxSize) {
            sample *= 2;
        }
        return sample;
    }
}
