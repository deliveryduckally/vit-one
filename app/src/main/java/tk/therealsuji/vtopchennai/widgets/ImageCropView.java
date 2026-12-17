package tk.therealsuji.vtopchennai.widgets;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import tk.therealsuji.vtopchennai.helpers.ImageCropUtil;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;

public class ImageCropView extends View {
    private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint overlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF imageRect = new RectF();
    private final RectF cropRect = new RectF();

    private Bitmap bitmap;
    private int sourceWidth;
    private int sourceHeight;
    private float outputAspect = 1f;
    private int accentColor;

    // Crop region in original source-image pixels.
    private float cropLeft;
    private float cropTop;
    private float cropWidth;
    private float cropHeight;

    private float lastTouchX;
    private float lastTouchY;

    public ImageCropView(Context context) {
        super(context);
        init();
    }

    public ImageCropView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ImageCropView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        overlayPaint.setColor(0xB3000000);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(2));
        accentColor = LiquidGlassAppearance.getAccentColor(getContext());
        borderPaint.setColor(accentColor);

        setClickable(true);
        setFocusable(true);
    }

    public void setAccentColor(int accentColor) {
        this.accentColor = accentColor;
        borderPaint.setColor(accentColor);
        invalidate();
    }

    public void setImage(@Nullable Bitmap bitmap, int sourceWidth, int sourceHeight, float outputAspect) {
        this.bitmap = bitmap;
        this.sourceWidth = Math.max(1, sourceWidth);
        this.sourceHeight = Math.max(1, sourceHeight);
        this.outputAspect = outputAspect > 0 ? outputAspect : 1f;
        resetCropRegion();
        invalidate();
    }

    public Rect getCropRegion() {
        int left = ImageCropUtil.clamp(Math.round(cropLeft), 0, Math.max(0, sourceWidth - 1));
        int top = ImageCropUtil.clamp(Math.round(cropTop), 0, Math.max(0, sourceHeight - 1));
        int width = ImageCropUtil.clamp(Math.round(cropWidth), 1, Math.max(1, sourceWidth - left));
        int height = ImageCropUtil.clamp(Math.round(cropHeight), 1, Math.max(1, sourceHeight - top));
        return new Rect(left, top, left + width, top + height);
    }

    private void resetCropRegion() {
        Rect region = ImageCropUtil.calculateSourceRegion(sourceWidth, sourceHeight, null, outputAspect);
        cropLeft = region.left;
        cropTop = region.top;
        cropWidth = region.width();
        cropHeight = region.height();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float getFitScale() {
        int viewWidth = getWidth();
        int viewHeight = getHeight();
        if (viewWidth <= 0 || viewHeight <= 0 || sourceWidth <= 0 || sourceHeight <= 0) {
            return 1f;
        }
        return Math.min(viewWidth / (float) sourceWidth, viewHeight / (float) sourceHeight);
    }

    private void updateGeometry() {
        int viewWidth = getWidth();
        int viewHeight = getHeight();
        float fitScale = getFitScale();

        float drawnWidth = sourceWidth * fitScale;
        float drawnHeight = sourceHeight * fitScale;
        float imageLeft = (viewWidth - drawnWidth) / 2f;
        float imageTop = (viewHeight - drawnHeight) / 2f;

        imageRect.set(imageLeft, imageTop, imageLeft + drawnWidth, imageTop + drawnHeight);

        float cropLeftDisp = imageLeft + cropLeft * fitScale;
        float cropTopDisp = imageTop + cropTop * fitScale;
        float cropRightDisp = cropLeftDisp + cropWidth * fitScale;
        float cropBottomDisp = cropTopDisp + cropHeight * fitScale;
        cropRect.set(cropLeftDisp, cropTopDisp, cropRightDisp, cropBottomDisp);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap == null || bitmap.isRecycled()) {
            return;
        }

        updateGeometry();

        canvas.drawBitmap(bitmap, null, imageRect, imagePaint);

        float viewWidth = getWidth();
        float viewHeight = getHeight();

        // Dim everything outside the selected portion.
        canvas.drawRect(0, 0, viewWidth, cropRect.top, overlayPaint);
        canvas.drawRect(0, cropRect.bottom, viewWidth, viewHeight, overlayPaint);
        canvas.drawRect(0, cropRect.top, cropRect.left, cropRect.bottom, overlayPaint);
        canvas.drawRect(cropRect.right, cropRect.top, viewWidth, cropRect.bottom, overlayPaint);

        canvas.drawRect(cropRect, borderPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (bitmap == null) {
            return false;
        }

        float fitScale = getFitScale();
        if (fitScale <= 0) {
            return false;
        }

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                return true;

            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - lastTouchX;
                float dy = event.getY() - lastTouchY;
                lastTouchX = event.getX();
                lastTouchY = event.getY();

                float sourceDx = dx / fitScale;
                float sourceDy = dy / fitScale;

                cropLeft = ImageCropUtil.clamp(cropLeft + sourceDx, 0, Math.max(0, sourceWidth - cropWidth));
                cropTop = ImageCropUtil.clamp(cropTop + sourceDy, 0, Math.max(0, sourceHeight - cropHeight));
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }
}
