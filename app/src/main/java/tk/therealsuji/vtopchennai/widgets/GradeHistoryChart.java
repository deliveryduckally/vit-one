package tk.therealsuji.vtopchennai.widgets;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;

/**
 * GPA-per-semester bar chart sized to the card width. Compact two-line labels
 * keep all semesters visible without horizontal scrolling or rotated text.
 */
public class GradeHistoryChart extends View {
    public static class Entry {
        public String label;
        public String season;   // winter / fall / summer / ...
        public double value;    // semester GPA (0-10)

        public Entry(String label, String season, double value) {
            this.label = label == null ? "" : label;
            this.season = season == null ? "" : season;
            this.value = value;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final List<Entry> entries = new ArrayList<>();

    private int accentColor;
    private int borderColor;
    private int textColor;

    public GradeHistoryChart(Context context) {
        super(context);
        init();
    }

    public GradeHistoryChart(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public GradeHistoryChart(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        Context context = getContext();
        accentColor = LiquidGlassAppearance.getAccentColor(context);
        borderColor = LiquidGlassAppearance.getBorderColor(context);
        textColor = LiquidGlassAppearance.getTextColor(context);
    }

    public void setEntries(List<Entry> entries) {
        this.entries.clear();
        if (entries != null) this.entries.addAll(entries);
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int availableWidth = MeasureSpec.getSize(widthMeasureSpec);
        int mode = MeasureSpec.getMode(widthMeasureSpec);
        int width = mode == MeasureSpec.UNSPECIFIED ? dp(320) : availableWidth;
        int height = dp(208);

        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float density = getResources().getDisplayMetrics().density;
        float width = getWidth();
        float height = getHeight();
        float leftPad = dp(34);
        float rightPad = dp(12);
        float topPad = dp(12);
        float bottomPad = dp(48);

        float chartLeft = leftPad;
        float chartRight = width - rightPad;
        float chartTop = topPad;
        float chartBottom = height - bottomPad;

        // axes + light gridlines
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.3f * density);
        paint.setColor(borderColor);
        canvas.drawLine(chartLeft, chartTop, chartLeft, chartBottom, paint);
        canvas.drawLine(chartLeft, chartBottom, chartRight, chartBottom, paint);

        float minValue = axisMinimum();
        float maxValue = 10f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(borderColor);
        paint.setStrokeWidth(0.7f * density);
        for (int mark = (int) minValue; mark <= 10; mark++) {
            float y = chartBottom - (chartBottom - chartTop) * ((mark - minValue) / (maxValue - minValue));
            canvas.drawLine(chartLeft, y, chartRight, y, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(textColor);
            paint.setTextSize(9 * density);
            canvas.drawText(String.valueOf(mark), 4 * density, y + 3 * density, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(borderColor);
            paint.setStrokeWidth(0.7f * density);
        }

        if (entries.isEmpty()) return;

        int count = entries.size();
        float slot = (chartRight - chartLeft) / count;
        float barWidth = Math.max(4 * density, slot * 0.48f);

        for (int i = 0; i < count; ++i) {
            Entry entry = entries.get(i);
            float value = (float) Math.max(minValue, Math.min(maxValue, entry.value));
            float barHeight = (chartBottom - chartTop) * ((value - minValue) / (maxValue - minValue));
            float barLeft = chartLeft + slot * i + (slot - barWidth) / 2f;
            float barTop = chartBottom - barHeight;
            float barCenter = barLeft + barWidth / 2f;

            // A soft filled bar with a crisp accent edge reads better than the
            // previous empty outlines, particularly in dark themes.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor((accentColor & 0x00FFFFFF) | 0x55000000);
            rect.set(barLeft, barTop, barLeft + barWidth, chartBottom);
            canvas.drawRoundRect(rect, 4 * density, 4 * density, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(accentColor);
            paint.setStrokeWidth(1.4f * density);
            canvas.drawRoundRect(rect, 4 * density, 4 * density, paint);

            // value on top
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(textColor);
            paint.setTextSize(9 * density);
            String valueText = String.format(java.util.Locale.getDefault(), "%.2f", value);
            float valueWidth = paint.measureText(valueText);
            canvas.drawText(valueText, barCenter - valueWidth / 2f, Math.max(chartTop + 9 * density, barTop - 3 * density), paint);

            // Compact labels make every semester fit into the card width.
            paint.setColor(textColor);
            paint.setTextSize(9 * density);
            String season = entry.season == null || entry.season.isEmpty() ? "Sem" : capitalize(entry.season);
            String term = compactTerm(entry.label);
            drawCentered(canvas, season, barCenter, chartBottom + 15 * density);
            drawCentered(canvas, term, barCenter, chartBottom + 29 * density);
        }
    }

    private void drawCentered(Canvas canvas, String text, float centerX, float baseline) {
        canvas.drawText(text, centerX - paint.measureText(text) / 2f, baseline, paint);
    }

    private static String capitalize(String value) {
        if (value == null || value.isEmpty()) return "Sem";
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private static String compactTerm(String label) {
        if (label == null || label.isEmpty()) return "";
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(20\\d{2}[-–]\\d{2})").matcher(label);
        return matcher.find() ? matcher.group(1).substring(2) : "";
    }

    private float axisMinimum() {
        if (entries.isEmpty()) return 0f;
        double lowest = 10d;
        for (Entry entry : entries) lowest = Math.min(lowest, entry.value);
        // Grades in a narrow high-GPA range become readable while results below
        // six still retain the conventional zero-to-ten scale.
        return lowest >= 6d ? Math.max(0f, (float) Math.floor(lowest) - 1f) : 0f;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
