package tk.therealsuji.vtopchennai.widgets;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;

public class InfoCard extends LinearLayout {
    private final AppCompatTextView key, value, supportingText;
    private final ScrollView scrollView;

    public InfoCard(Context context) {
        super(context);

        this.key = new AppCompatTextView(context);
        this.value = new AppCompatTextView(context);
        this.supportingText = new AppCompatTextView(context);
        this.supportingText.setId(R.id.info_card_supporting_button);
        this.scrollView = new ScrollView(context);
        this.initialize(context);
    }

    public InfoCard(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);

        this.key = new AppCompatTextView(context);
        this.value = new AppCompatTextView(context);
        this.supportingText = new AppCompatTextView(context);
        this.supportingText.setId(R.id.info_card_supporting_button);
        this.scrollView = new ScrollView(context);

        TypedArray a = context.getTheme().obtainStyledAttributes(attrs, R.styleable.InfoCard, 0, 0);

        try {
            this.key.setText(a.getString(R.styleable.InfoCard_key));
            this.value.setText(a.getString(R.styleable.InfoCard_value));
        } finally {
            a.recycle();
        }

        this.initialize(context);
    }

    private void initialize(Context context) {
        float pixelDensity = context.getResources().getDisplayMetrics().density;
        int textColor = LiquidGlassAppearance.getTextColor(context);

        this.key.setTextColor(textColor);
        this.key.setTextSize(16);
        this.key.setGravity(Gravity.CENTER);
        this.key.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        this.key.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        this.value.setTextColor(textColor);
        this.value.setTextSize(38);
        this.value.setTypeface(Typeface.DEFAULT_BOLD);
        this.value.setGravity(Gravity.CENTER);
        this.value.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        this.value.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        this.supportingText.setTextColor(textColor);
        this.supportingText.setTextSize(12);
        this.supportingText.setGravity(Gravity.CENTER);
        this.supportingText.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        this.supportingText.setVisibility(GONE);
        this.supportingText.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT
        ));
        content.addView(this.value);
        content.addView(this.key);
        content.addView(this.supportingText);

        this.scrollView.setFillViewport(true);
        this.scrollView.setVerticalScrollBarEnabled(false);
        this.scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        this.scrollView.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        this.scrollView.addView(content);

        this.setOrientation(VERTICAL);
        this.setPadding(
                (int) (12 * pixelDensity),
                (int) (12 * pixelDensity),
                (int) (12 * pixelDensity),
                (int) (12 * pixelDensity)
        );

        this.setBackground(LiquidGlassAppearance.createGlassSurface(context));
        this.addView(this.scrollView);
    }

    public void setKey(String key) {
        this.key.setText(key);
    }

    public void setValue(String value) {
        this.value.setText(value);
    }

    public void setSupportingTextOnClickListener(View.OnClickListener listener) {
        Context context = getContext();
        float pixelDensity = context.getResources().getDisplayMetrics().density;
        boolean hasListener = listener != null;

        supportingText.setOnClickListener(listener);
        supportingText.setClickable(hasListener);
        supportingText.setFocusable(hasListener);
        supportingText.setPadding(
                (int) (8 * pixelDensity),
                (int) (4 * pixelDensity),
                (int) (8 * pixelDensity),
                (int) (4 * pixelDensity)
        );

        if (hasListener) {
            supportingText.setBackground(LiquidGlassAppearance.createGlassSurface(context));
            int accentColor = LiquidGlassAppearance.getAccentColor(context);
            supportingText.setTextColor(accentColor);
            supportingText.post(() -> supportingText.setTextColor(accentColor));
            supportingText.setMinWidth((int) (72 * pixelDensity));
            supportingText.setMinHeight((int) (32 * pixelDensity));

            LayoutParams params = (LayoutParams) supportingText.getLayoutParams();
            if (params != null) {
                params.width = LayoutParams.WRAP_CONTENT;
                params.gravity = Gravity.CENTER;
                params.topMargin = (int) (4 * pixelDensity);
                supportingText.setLayoutParams(params);
            }
        }
    }

    public void setSupportingText(String text) {
        if (text == null || text.isEmpty()) {
            this.supportingText.setVisibility(GONE);
            this.value.setTextSize(38);
            this.key.setTextSize(16);
            return;
        }

        this.value.setTextSize(36);
        this.key.setTextSize(13);
        this.supportingText.setText(text);
        this.supportingText.setVisibility(VISIBLE);
    }
}
