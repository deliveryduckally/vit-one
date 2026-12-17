package tk.therealsuji.vtopchennai.helpers;

/**
 * Pure Java port of the trained image CAPTCHA solver ("image solver"). Each captcha image is a
 * 200x40 picture containing {@link #NUM_CHARACTERS} characters. Every character block is reduced to
 * a {@link #BLOCK_ROWS}x{@link #BLOCK_COLS} binary matrix, which is classified by a single-layer
 * softmax network trained offline. {@link #LABELS} lists the recognised character set.
 */
public final class CaptchaSolverCore {
    public static final int WIDTH = 200;
    public static final int HEIGHT = 40;
    public static final int NUM_CHARACTERS = 6;
    public static final String LABELS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    public static final int BLOCK_ROWS = 22;
    public static final int BLOCK_COLS = 24;
    public static final int BLOCK_SIZE = BLOCK_ROWS * BLOCK_COLS; // 528
    public static final int NUM_LABELS = 32;

    private final float[][] weights; // [BLOCK_SIZE][NUM_LABELS]
    private final float[] biases;    // [NUM_LABELS]

    public CaptchaSolverCore(float[][] weights, float[] biases) {
        this.weights = weights;
        this.biases = biases;
    }

    /**
     * Solves a captcha from a {@link #WIDTH}x{@link #HEIGHT} image.
     *
     * @param argbPixels Pixels in Android {@code Color} (AARRGGBB) format, row-major, length
     *     {@link #WIDTH}*{@link #HEIGHT}.
     * @return The predicted {@link #NUM_CHARACTERS}-character captcha text. Unknown character
     *     positions are rendered as {@code '?'}.
     */
    public String solve(int[] argbPixels) {
        int[] features = extractFeatures(argbPixels);

        StringBuilder output = new StringBuilder(NUM_CHARACTERS);
        for (int i = 0; i < NUM_CHARACTERS; ++i) {
            output.append(classifyBlock(extractBlock(features, i)));
        }

        return output.toString();
    }

    /**
     * Combined "colored-and-not-bright" feature per pixel: min(saturation, 255 - luminance). A
     * text pixel must BOTH be saturated (a real color, not greyish noise) AND dark relative to
     * the background.
     */
    private static int[] extractFeatures(int[] argbPixels) {
        int[] features = new int[WIDTH * HEIGHT];

        for (int p = 0; p < features.length; ++p) {
            int color = argbPixels[p];
            int r = (color >> 16) & 0xFF;
            int g = (color >> 8) & 0xFF;
            int b = color & 0xFF;

            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            int saturation = max == 0 ? 0 : (int) Math.round(((max - min) * 255.0) / max);
            int invertedLuminance = 255 - (int) Math.round(0.299 * r + 0.587 * g + 0.114 * b);

            features[p] = Math.min(saturation, invertedLuminance);
        }

        return features;
    }

    /**
     * Slices the block for character {@code index} and binarises it: pixels above the block
     * average become 1, everything else 0. Returns the block flattened row-major.
     */
    private static int[] extractBlock(int[] features, int index) {
        int x1 = (index + 1) * 25 + 2;
        int y1 = 7 + 5 * (index % 2) + 1;
        int x2 = (index + 2) * 25 + 1;
        int y2 = 35 - 5 * ((index + 1) % 2);

        int[] block = new int[BLOCK_SIZE];
        int p = 0;
        for (int row = y1; row < y2; ++row) {
            for (int col = x1; col < x2; ++col) {
                block[p++] = features[row * WIDTH + col];
            }
        }

        long sum = 0;
        for (int value : block) {
            sum += value;
        }
        double average = (double) sum / BLOCK_SIZE;

        for (p = 0; p < BLOCK_SIZE; ++p) {
            block[p] = block[p] > average ? 1 : 0;
        }

        return block;
    }

    /** Runs a single-layer softmax classifier over a binarised block. */
    private char classifyBlock(int[] block) {
        double[] logits = new double[NUM_LABELS];
        for (int k = 0; k < BLOCK_SIZE; ++k) {
            if (block[k] == 0) {
                continue;
            }

            float[] weightRow = weights[k];
            for (int j = 0; j < NUM_LABELS; ++j) {
                logits[j] += weightRow[j];
            }
        }

        for (int j = 0; j < NUM_LABELS; ++j) {
            logits[j] += biases[j];
        }

        // Softmax (the argmax is unchanged by it, but keep parity with the trained model)
        double sum = 0;
        double[] probabilities = new double[NUM_LABELS];
        for (int j = 0; j < NUM_LABELS; ++j) {
            probabilities[j] = Math.exp(logits[j]);
            sum += probabilities[j];
        }

        int bestIndex = -1;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (int j = 0; j < NUM_LABELS; ++j) {
            double value = probabilities[j] / sum;
            if (value > bestValue) {  // NaN never wins; bestIndex stays -1 if all are NaN
                bestValue = value;
                bestIndex = j;
            }
        }

        // NaN check: original uses indexOf(max); NaN can never be found
        if (bestIndex < 0) {
            return '?';
        }

        return LABELS.charAt(bestIndex);
    }
}
