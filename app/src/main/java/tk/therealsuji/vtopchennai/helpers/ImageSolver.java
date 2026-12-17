package tk.therealsuji.vtopchennai.helpers;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import tk.therealsuji.vtopchennai.R;

/**
 * Automatic CAPTCHA solver. Runs the pre-trained "image solver" model bundled in {@code
 * res/raw/captcha_model.json} against captcha images (the CAPTCHA where the user would otherwise
 * type the characters shown in a picture).
 */
public class ImageSolver {
    private static ImageSolver instance;

    private final CaptchaSolverCore solverCore;

    private ImageSolver(CaptchaSolverCore solverCore) {
        this.solverCore = solverCore;
    }

    public static synchronized ImageSolver getInstance(Context context) throws Exception {
        if (instance == null) {
            instance = new ImageSolver(loadModel(context.getApplicationContext()));
        }

        return instance;
    }

    private static CaptchaSolverCore loadModel(Context context) throws Exception {
        String modelJson;
        try (InputStream inputStream = context.getResources().openRawResource(R.raw.captcha_model)) {
            java.io.ByteArrayOutputStream outputStream = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;

            while ((read = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, read);
            }

            modelJson = new String(outputStream.toByteArray(), StandardCharsets.UTF_8);
        }

        JSONObject model = new JSONObject(modelJson);
        JSONArray weightsArray = model.getJSONArray("weights");
        JSONArray biasesArray = model.getJSONArray("biases");

        float[][] weights = new float[weightsArray.length()][];
        for (int i = 0; i < weightsArray.length(); ++i) {
            JSONArray rowArray = weightsArray.getJSONArray(i);
            float[] row = new float[rowArray.length()];
            for (int j = 0; j < rowArray.length(); ++j) {
                row[j] = (float) rowArray.getDouble(j);
            }
            weights[i] = row;
        }

        float[] biases = new float[biasesArray.length()];
        for (int i = 0; i < biasesArray.length(); ++i) {
            biases[i] = (float) biasesArray.getDouble(i);
        }

        return new CaptchaSolverCore(weights, biases);
    }

    /**
     * Solves a captcha image.
     *
     * @param captchaImage The captcha bitmap (it is scaled to {@link CaptchaSolverCore#WIDTH}x
     *     {@link CaptchaSolverCore#HEIGHT} if necessary).
     * @return The predicted captcha text.
     */
    public String solve(Bitmap captchaImage) {
        Bitmap scaledImage = captchaImage;
        boolean isScaledCopy = false;

        if (captchaImage.getWidth() != CaptchaSolverCore.WIDTH
                || captchaImage.getHeight() != CaptchaSolverCore.HEIGHT) {
            scaledImage = Bitmap.createScaledBitmap(
                    captchaImage, CaptchaSolverCore.WIDTH, CaptchaSolverCore.HEIGHT, true);
            isScaledCopy = scaledImage != captchaImage;
        }

        int[] pixels = new int[CaptchaSolverCore.WIDTH * CaptchaSolverCore.HEIGHT];
        scaledImage.getPixels(pixels, 0, CaptchaSolverCore.WIDTH, 0, 0, CaptchaSolverCore.WIDTH, CaptchaSolverCore.HEIGHT);

        if (isScaledCopy) {
            scaledImage.recycle();
        }

        return this.solverCore.solve(pixels);
    }
}
