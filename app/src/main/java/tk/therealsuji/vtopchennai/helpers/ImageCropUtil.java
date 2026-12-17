package tk.therealsuji.vtopchennai.helpers;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Rect;

import androidx.annotation.Nullable;

import java.io.IOException;

public final class ImageCropUtil {
    private ImageCropUtil() {
    }

    /**
     * Returns a source-pixel region with the requested output aspect ratio. A null/invalid
     * requested region picks the largest centered portion of the source image.
     */
    public static Rect calculateSourceRegion(
            int sourceWidth,
            int sourceHeight,
            @Nullable Rect requestedRegion,
            float outputAspect
    ) {
        int safeSourceWidth = Math.max(1, sourceWidth);
        int safeSourceHeight = Math.max(1, sourceHeight);
        float aspect = outputAspect > 0 ? outputAspect : 1f;

        if (requestedRegion != null && requestedRegion.width() > 0 && requestedRegion.height() > 0) {
            int width = Math.max(1, Math.min(requestedRegion.width(), safeSourceWidth));
            int height = Math.max(1, Math.min(requestedRegion.height(), safeSourceHeight));
            int left = clamp(requestedRegion.left, 0, safeSourceWidth - width);
            int top = clamp(requestedRegion.top, 0, safeSourceHeight - height);
            return new Rect(left, top, left + width, top + height);
        }

        int cropWidth;
        int cropHeight;
        if (safeSourceWidth / (float) safeSourceHeight > aspect) {
            cropHeight = safeSourceHeight;
            cropWidth = Math.max(1, Math.min(safeSourceWidth, Math.round(safeSourceHeight * aspect)));
        } else {
            cropWidth = safeSourceWidth;
            cropHeight = Math.max(1, Math.min(safeSourceHeight, Math.round(safeSourceWidth / aspect)));
        }

        int left = Math.max(0, (safeSourceWidth - cropWidth) / 2);
        int top = Math.max(0, (safeSourceHeight - cropHeight) / 2);
        return new Rect(left, top, left + cropWidth, top + cropHeight);
    }

    /**
     * Crops the original encoded image to {@code sourceRegion} and scales that portion to
     * exactly {@code outputWidth} x {@code outputHeight}. The caller owns recycling the result.
     */
    public static Bitmap renderCroppedBitmap(
            byte[] imageBytes,
            Rect sourceRegion,
            int outputWidth,
            int outputHeight
    ) throws IOException {
        if (imageBytes == null || imageBytes.length == 0) {
            throw new IOException("The selected image could not be read.");
        }

        int safeOutputWidth = Math.max(1, outputWidth);
        int safeOutputHeight = Math.max(1, outputHeight);
        Bitmap regionBitmap = null;
        BitmapRegionDecoder decoder = null;

        try {
            decoder = BitmapRegionDecoder.newInstance(imageBytes, 0, imageBytes.length, false);
            if (decoder == null) {
                throw new IOException("The selected image could not be read.");
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            regionBitmap = decoder.decodeRegion(sourceRegion, options);
            if (regionBitmap == null || regionBitmap.getWidth() <= 0 || regionBitmap.getHeight() <= 0) {
                throw new IOException("The selected image could not be read.");
            }

            Bitmap scaled = Bitmap.createScaledBitmap(regionBitmap, safeOutputWidth, safeOutputHeight, true);
            if (scaled != regionBitmap) {
                regionBitmap.recycle();
                regionBitmap = null;
            } else {
                regionBitmap = null;
            }
            return scaled;
        } finally {
            if (decoder != null) {
                decoder.recycle();
            }
            if (regionBitmap != null && !regionBitmap.isRecycled()) {
                regionBitmap.recycle();
            }
        }
    }

    public static int clamp(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }

    public static float clamp(float value, float min, float max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }
}
