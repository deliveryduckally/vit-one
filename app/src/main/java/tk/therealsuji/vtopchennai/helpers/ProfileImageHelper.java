package tk.therealsuji.vtopchennai.helpers;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.net.Uri;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import tk.therealsuji.vtopchennai.R;

public final class ProfileImageHelper {
    public static final long MAX_PROFILE_IMAGE_BYTES = 12L * 1024L * 1024L;
    public static final int MAX_ORIGINAL_DIMENSION = 8192;
    public static final int OUTPUT_SIZE = 512;
    public static final String PROFILE_IMAGE_ENABLED_KEY = "profileImageEnabled";

    private static final String PROFILE_IMAGE_FILE = "profile_image.jpg";
    private static final String PROFILE_IMAGE_TEMP_FILE = "profile_image_tmp.jpg";
    private static final List<String> ACCEPTED_MIME_TYPES = Arrays.asList(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    );

    private ProfileImageHelper() {
    }

    public static File getProfileImageFile(Context context) {
        return new File(context.getFilesDir(), PROFILE_IMAGE_FILE);
    }

    public static boolean hasProfileImage(Context context) {
        return isProfileImageEnabled(context) && hasStoredProfileImage(context);
    }

    public static boolean hasStoredProfileImage(Context context) {
        File image = getProfileImageFile(context);
        return image.isFile() && image.length() > 0;
    }

    public static boolean isProfileImageEnabled(Context context) {
        return SettingsRepository.getSharedPreferences(context)
                .getBoolean(PROFILE_IMAGE_ENABLED_KEY, true);
    }

    public static void setProfileImageEnabled(Context context, boolean enabled) {
        SettingsRepository.getSharedPreferences(context)
                .edit()
                .putBoolean(PROFILE_IMAGE_ENABLED_KEY, enabled)
                .apply();
    }

    public static void setProfileImage(Context context, Uri sourceUri) throws ProfileImageException {
        setProfileImage(context, sourceUri, null);
    }

    public static void setProfileImage(
            Context context,
            Uri sourceUri,
            @Nullable Rect sourceRegion
    ) throws ProfileImageException {
        if (sourceUri == null) {
            throw new ProfileImageException("No image was selected.");
        }

        ContentResolver contentResolver = context.getContentResolver();
        String mimeType;
        try {
            mimeType = contentResolver.getType(sourceUri);
        } catch (SecurityException e) {
            throw new ProfileImageException("The selected image could not be opened.", e);
        }

        if (mimeType != null && !ACCEPTED_MIME_TYPES.contains(mimeType.toLowerCase(Locale.ROOT))) {
            throw new ProfileImageException("Choose a JPG, PNG or WebP image.");
        }

        byte[] imageBytes = readImageBytes(contentResolver, sourceUri);
        if (imageBytes.length == 0) {
            throw new ProfileImageException("The selected image is empty.");
        }

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, bounds);

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new ProfileImageException("The selected image could not be read.");
        }

        String decodedMimeType = bounds.outMimeType;
        if (decodedMimeType != null
                && !ACCEPTED_MIME_TYPES.contains(decodedMimeType.toLowerCase(Locale.ROOT))) {
            throw new ProfileImageException("Choose a JPG, PNG or WebP image.");
        }

        if (bounds.outWidth > MAX_ORIGINAL_DIMENSION || bounds.outHeight > MAX_ORIGINAL_DIMENSION) {
            throw new ProfileImageException(
                    "Image dimensions must not exceed " + MAX_ORIGINAL_DIMENSION + " × " + MAX_ORIGINAL_DIMENSION + "."
            );
        }

        writeCroppedSquareImage(context, imageBytes, bounds.outWidth, bounds.outHeight, sourceRegion);
    }

    public static void applyToView(Context context, ImageView view) {
        float pixelDensity = context.getResources().getDisplayMetrics().density;
        int defaultPadding = (int) (7 * pixelDensity);

        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                int width = view.getWidth();
                int height = view.getHeight();
                if (width <= 0 || height <= 0) {
                    return;
                }
                int size = Math.min(width, height);
                int left = (width - size) / 2;
                int top = (height - size) / 2;
                outline.setOval(left, top, left + size, top + size);
            }
        });
        view.setClipToOutline(true);

        if (hasProfileImage(context)) {
            Bitmap bitmap = BitmapFactory.decodeFile(getProfileImageFile(context).getAbsolutePath());
            if (bitmap != null) {
                view.setImageBitmap(bitmap);
                view.setImageTintList(null);
                view.setScaleType(ImageView.ScaleType.CENTER_CROP);
                view.setPadding(0, 0, 0, 0);
            } else {
                showDefaultIcon(context, view, defaultPadding);
            }
        } else {
            showDefaultIcon(context, view, defaultPadding);
        }
    }

    private static void showDefaultIcon(Context context, ImageView view, int padding) {
        view.setImageResource(R.drawable.ic_profile);
        view.setImageTintList(ColorStateList.valueOf(LiquidGlassAppearance.getAccentColor(context)));
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setPadding(padding, padding, padding, padding);
    }

    private static byte[] readImageBytes(ContentResolver contentResolver, Uri sourceUri) throws ProfileImageException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int totalBytes = 0;

        try (InputStream input = contentResolver.openInputStream(sourceUri)) {
            if (input == null) {
                throw new ProfileImageException("The selected image could not be opened.");
            }

            int read;
            while ((read = input.read(buffer)) != -1) {
                totalBytes += read;
                if (totalBytes > MAX_PROFILE_IMAGE_BYTES) {
                    throw new ProfileImageException("Image must be smaller than 12 MB.");
                }
                output.write(buffer, 0, read);
            }
        } catch (IOException | SecurityException e) {
            throw new ProfileImageException("The selected image could not be read.", e);
        }

        return output.toByteArray();
    }

    private static void writeCroppedSquareImage(
            Context context,
            byte[] imageBytes,
            int originalWidth,
            int originalHeight,
            @Nullable Rect sourceRegion
    ) throws ProfileImageException {
        Bitmap cropped = null;
        File tempFile = new File(context.getFilesDir(), PROFILE_IMAGE_TEMP_FILE);

        try {
            Rect sourceRect = ImageCropUtil.calculateSourceRegion(originalWidth, originalHeight, sourceRegion, 1f);
            cropped = ImageCropUtil.renderCroppedBitmap(imageBytes, sourceRect, OUTPUT_SIZE, OUTPUT_SIZE);

            try (FileOutputStream output = new FileOutputStream(tempFile)) {
                if (!cropped.compress(Bitmap.CompressFormat.JPEG, 92, output)) {
                    throw new ProfileImageException("The selected image could not be prepared.");
                }
            }

            File outputFile = getProfileImageFile(context);
            if (outputFile.exists() && !outputFile.delete()) {
                throw new ProfileImageException("The current profile photo could not be replaced.");
            }
            if (!tempFile.renameTo(outputFile)) {
                throw new ProfileImageException("The selected image could not be saved.");
            }
        } catch (IOException e) {
            throw new ProfileImageException("The selected image could not be saved.", e);
        } catch (OutOfMemoryError e) {
            throw new ProfileImageException("The selected image is too large to process.", e);
        } finally {
            if (tempFile.exists()) {
                tempFile.delete();
            }
            if (cropped != null && !cropped.isRecycled()) {
                cropped.recycle();
            }
        }
    }

    public static final class ProfileImageException extends Exception {
        public ProfileImageException(String message) {
            super(message);
        }

        public ProfileImageException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
