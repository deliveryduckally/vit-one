package tk.therealsuji.vtopchennai.helpers;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.DisplayMetrics;
import android.view.Gravity;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class BackgroundImageHelper {
    public static final long MAX_BACKGROUND_IMAGE_BYTES = 12L * 1024L * 1024L;
    public static final int MAX_ORIGINAL_DIMENSION = 8192;
    public static final int MAX_BACKGROUND_IMAGE_BYTES_MB = (int) (MAX_BACKGROUND_IMAGE_BYTES / (1024 * 1024));

    public static final String BACKGROUND_IMAGE_ENABLED_KEY = "backgroundImageEnabled";

    private static final String BACKGROUND_IMAGE_FILE = "background_image.jpg";
    private static final String BACKGROUND_IMAGE_TEMP_FILE = "background_image_tmp.jpg";
    private static final List<String> ACCEPTED_MIME_TYPES = Arrays.asList(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    );

    private BackgroundImageHelper() {
    }

    public static File getBackgroundImageFile(Context context) {
        return new File(context.getFilesDir(), BACKGROUND_IMAGE_FILE);
    }

    public static boolean hasBackgroundImage(Context context) {
        return isBackgroundImageEnabled(context) && hasStoredBackgroundImage(context);
    }

    public static boolean hasStoredBackgroundImage(Context context) {
        File image = getBackgroundImageFile(context);
        return image.isFile() && image.length() > 0;
    }

    public static boolean isBackgroundImageEnabled(Context context) {
        return SettingsRepository.getSharedPreferences(context)
                .getBoolean(BACKGROUND_IMAGE_ENABLED_KEY, true);
    }

    public static void setBackgroundImageEnabled(Context context, boolean enabled) {
        SettingsRepository.getSharedPreferences(context)
                .edit()
                .putBoolean(BACKGROUND_IMAGE_ENABLED_KEY, enabled)
                .apply();
    }

    public static boolean clearBackgroundImage(Context context) {
        File image = getBackgroundImageFile(context);
        return !image.exists() || image.delete();
    }

    public static void setBackgroundImage(Context context, Uri sourceUri) throws BackgroundImageException {
        setBackgroundImage(context, sourceUri, null);
    }

    public static void setBackgroundImage(
            Context context,
            Uri sourceUri,
            @Nullable Rect sourceRegion
    ) throws BackgroundImageException {
        if (sourceUri == null) {
            throw new BackgroundImageException("No image was selected.");
        }

        ContentResolver contentResolver = context.getContentResolver();
        String mimeType;
        try {
            mimeType = contentResolver.getType(sourceUri);
        } catch (SecurityException e) {
            throw new BackgroundImageException("The selected image could not be opened.", e);
        }
        if (mimeType != null && !ACCEPTED_MIME_TYPES.contains(mimeType.toLowerCase(Locale.ROOT))) {
            throw new BackgroundImageException("Choose a JPG, PNG or WebP image.");
        }

        byte[] imageBytes = readImageBytes(contentResolver, sourceUri);
        if (imageBytes.length == 0) {
            throw new BackgroundImageException("The selected image is empty.");
        }

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, bounds);

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new BackgroundImageException("The selected image could not be read.");
        }

        String decodedMimeType = bounds.outMimeType;
        if (decodedMimeType != null
                && !ACCEPTED_MIME_TYPES.contains(decodedMimeType.toLowerCase(Locale.ROOT))) {
            throw new BackgroundImageException("Choose a JPG, PNG or WebP image.");
        }

        if (bounds.outWidth > MAX_ORIGINAL_DIMENSION || bounds.outHeight > MAX_ORIGINAL_DIMENSION) {
            throw new BackgroundImageException(
                    "Image dimensions must not exceed " + MAX_ORIGINAL_DIMENSION + " × " + MAX_ORIGINAL_DIMENSION + "."
            );
        }

        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int targetWidth = Math.max(1, metrics.widthPixels);
        int targetHeight = Math.max(1, metrics.heightPixels);

        writeCroppedImage(
                context,
                imageBytes,
                bounds.outWidth,
                bounds.outHeight,
                sourceRegion,
                targetWidth,
                targetHeight
        );
    }

    public static Drawable createBackgroundDrawable(Context context, int fallbackColor) {
        if (!hasBackgroundImage(context)) {
            return new ColorDrawable(fallbackColor);
        }

        Bitmap bitmap = BitmapFactory.decodeFile(getBackgroundImageFile(context).getAbsolutePath());
        if (bitmap == null) {
            return new ColorDrawable(fallbackColor);
        }

        BitmapDrawable drawable = new BitmapDrawable(context.getResources(), bitmap);
        drawable.setGravity(Gravity.FILL);
        return drawable;
    }

    private static byte[] readImageBytes(ContentResolver contentResolver, Uri sourceUri) throws BackgroundImageException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int totalBytes = 0;

        try (InputStream input = contentResolver.openInputStream(sourceUri)) {
            if (input == null) {
                throw new BackgroundImageException("The selected image could not be opened.");
            }

            int read;
            while ((read = input.read(buffer)) != -1) {
                totalBytes += read;
                if (totalBytes > MAX_BACKGROUND_IMAGE_BYTES) {
                    throw new BackgroundImageException("Image must be smaller than 12 MB.");
                }
                output.write(buffer, 0, read);
            }
        } catch (IOException | SecurityException e) {
            throw new BackgroundImageException("The selected image could not be read.", e);
        }

        return output.toByteArray();
    }

    private static void writeCroppedImage(
            Context context,
            byte[] imageBytes,
            int originalWidth,
            int originalHeight,
            @Nullable Rect sourceRegion,
            int targetWidth,
            int targetHeight
    ) throws BackgroundImageException {
        Bitmap cropped = null;
        File tempFile = new File(context.getFilesDir(), BACKGROUND_IMAGE_TEMP_FILE);

        try {
            Rect sourceRect = ImageCropUtil.calculateSourceRegion(
                    originalWidth,
                    originalHeight,
                    sourceRegion,
                    targetWidth / (float) targetHeight
            );
            cropped = ImageCropUtil.renderCroppedBitmap(imageBytes, sourceRect, targetWidth, targetHeight);

            try (FileOutputStream output = new FileOutputStream(tempFile)) {
                if (!cropped.compress(Bitmap.CompressFormat.JPEG, 92, output)) {
                    throw new BackgroundImageException("The selected image could not be prepared.");
                }
            }

            File outputFile = getBackgroundImageFile(context);
            if (outputFile.exists() && !outputFile.delete()) {
                throw new BackgroundImageException("The current background image could not be replaced.");
            }
            if (!tempFile.renameTo(outputFile)) {
                throw new BackgroundImageException("The selected image could not be saved.");
            }
        } catch (IOException e) {
            throw new BackgroundImageException("The selected image could not be saved.", e);
        } catch (OutOfMemoryError e) {
            throw new BackgroundImageException("The selected image is too large to process.", e);
        } finally {
            if (tempFile.exists()) {
                tempFile.delete();
            }
            if (cropped != null && !cropped.isRecycled()) {
                cropped.recycle();
            }
        }
    }

    public static final class BackgroundImageException extends Exception {
        public BackgroundImageException(String message) {
            super(message);
        }

        public BackgroundImageException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
