package tk.therealsuji.vtopchennai.helpers;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.widgets.ImageCropView;

public final class ImageCropDialog {
    private static final long MAX_IMAGE_BYTES = 12L * 1024L * 1024L;
    private static final int DISPLAY_TARGET = 1024;

    private ImageCropDialog() {
    }

    public interface OnCropListener {
        void onCrop(Rect sourceRegion);
    }

    public interface OnErrorListener {
        void onError(String message);
    }

    public static void show(
            Context context,
            Uri sourceUri,
            int outputWidth,
            int outputHeight,
            OnCropListener onCrop,
            OnErrorListener onError
    ) {
        if (sourceUri == null) {
            onError.onError(context.getString(R.string.could_not_read_image));
            return;
        }

        byte[] imageBytes;
        try {
            imageBytes = readImageBytes(context.getContentResolver(), sourceUri);
        } catch (Exception e) {
            onError.onError(context.getString(R.string.could_not_read_image));
            return;
        }

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, bounds);

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            onError.onError(context.getString(R.string.could_not_read_image));
            return;
        }

        Bitmap displayBitmap;
        try {
            BitmapFactory.Options displayOptions = new BitmapFactory.Options();
            displayOptions.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, DISPLAY_TARGET, DISPLAY_TARGET);
            displayBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, displayOptions);
        } catch (OutOfMemoryError e) {
            onError.onError(context.getString(R.string.image_too_large));
            return;
        } catch (RuntimeException e) {
            onError.onError(context.getString(R.string.could_not_read_image));
            return;
        }

        if (displayBitmap == null) {
            onError.onError(context.getString(R.string.could_not_read_image));
            return;
        }

        View content = LayoutInflater.from(context).inflate(R.layout.layout_dialog_image_crop, null, false);
        ImageCropView cropView = content.findViewById(R.id.image_crop_view);
        TextView cancelButton = content.findViewById(R.id.button_cancel_crop);
        TextView applyButton = content.findViewById(R.id.button_apply_crop);
        TextView instruction = content.findViewById(R.id.text_view_crop_instruction);

        int accentColor = LiquidGlassAppearance.getAccentColor(context);
        int textColor = LiquidGlassAppearance.getTextColor(context);

        if (instruction != null) {
            instruction.setText(R.string.choose_which_portion);
            instruction.setTextColor(textColor);
        }

        float outputAspect = outputHeight > 0 ? outputWidth / (float) outputHeight : 1f;
        cropView.setImage(displayBitmap, bounds.outWidth, bounds.outHeight, outputAspect);
        cropView.setAccentColor(accentColor);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.choose_crop)
                .setView(content)
                .create();

        cancelButton.setOnClickListener(view -> dialog.dismiss());
        applyButton.setOnClickListener(view -> {
            Rect region = cropView.getCropRegion();
            dialog.dismiss();
            onCrop.onCrop(region);
        });

        dialog.setOnDismissListener(dialogInterface -> {
            if (!displayBitmap.isRecycled()) {
                displayBitmap.recycle();
            }
        });

        // Theme must be applied before AND after show: Material dialog
        // inflation can overwrite plain Button backgrounds on show.
        styleCropButtons(context, cancelButton, applyButton);
        dialog.show();
        LiquidGlassAppearance.applyToDialog(context, dialog);
        styleCropButtons(context, cancelButton, applyButton);
    }

    private static void styleCropButtons(Context context, TextView cancelButton, TextView applyButton) {
        if (cancelButton != null) {
            cancelButton.setStateListAnimator(null);
            LiquidGlassAppearance.applySecondaryButton(context, cancelButton, cancelButton);
        }
        if (applyButton != null) {
            applyButton.setStateListAnimator(null);
            LiquidGlassAppearance.applyAccentButton(context, applyButton, applyButton);
        }
    }

    private static byte[] readImageBytes(ContentResolver contentResolver, Uri sourceUri) throws IOException {
        try (InputStream input = contentResolver.openInputStream(sourceUri)) {
            if (input == null) {
                throw new IOException("The selected image could not be opened.");
            }

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int totalBytes = 0;
            int read;

            while ((read = input.read(buffer)) != -1) {
                totalBytes += read;
                if (totalBytes > MAX_IMAGE_BYTES) {
                    throw new IOException("Image must be smaller than 12 MB.");
                }
                output.write(buffer, 0, read);
            }

            return output.toByteArray();
        } catch (SecurityException e) {
            throw new IOException("The selected image could not be read.", e);
        }
    }

    private static int calculateInSampleSize(int width, int height, int targetWidth, int targetHeight) {
        int inSampleSize = 1;
        int halfWidth = width / 2;
        int halfHeight = height / 2;

        while ((halfWidth / inSampleSize) >= targetWidth && (halfHeight / inSampleSize) >= targetHeight) {
            inSampleSize *= 2;
        }

        return inSampleSize;
    }
}
