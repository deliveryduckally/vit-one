package tk.therealsuji.vtopchennai.widgets;

import android.content.Context;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.adapters.ProfileItemAdapter;
import tk.therealsuji.vtopchennai.fragments.ProfileFragment;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;

public class ProfileGroup extends LinearLayout {
    AppCompatTextView title;
    RecyclerView profileItemsView;

    public ProfileGroup(Context context) {
        super(context);

        this.initialize();
    }

    public ProfileGroup(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);

        this.initialize();
    }

    public void initialize() {
        float pixelDensity = this.getContext().getResources().getDisplayMetrics().density;

        int textColor = LiquidGlassAppearance.getTextColor(this.getContext());

        this.title = new AppCompatTextView(this.getContext());
        this.title.setPadding(
                (int) (20 * pixelDensity),
                (int) (10 * pixelDensity),
                (int) (20 * pixelDensity),
                (int) (5 * pixelDensity)
        );
        this.title.setTextSize(15);
        this.title.setTextColor(textColor);
        this.title.setTypeface(this.title.getTypeface(), Typeface.BOLD);

        this.addView(this.title);

        this.profileItemsView = new RecyclerView(this.getContext());
        RecyclerView.LayoutParams profileItemsViewParams = new RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
        );
        this.profileItemsView.setLayoutParams(profileItemsViewParams);
        this.profileItemsView.setLayoutManager(new LinearLayoutManager(this.getContext()));

        this.addView(this.profileItemsView);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT
        );
        int groupMargin = (int) (14 * pixelDensity);
        params.setMargins(groupMargin, groupMargin, groupMargin, 0);
        this.setLayoutParams(params);
        this.setOrientation(VERTICAL);
        this.setPadding(0, 0, 0, (int) (8 * pixelDensity));
        this.setBackground(LiquidGlassAppearance.createGlassSurface(this.getContext()));
        this.setElevation(0);
    }

    public void initializeProfileGroup(int profileGroup, ProfileFragment.ItemData[] profileItems) {
        String title = this.getContext().getString(profileGroup);
        this.title.setText(title);
        this.profileItemsView.setAdapter(new ProfileItemAdapter(profileItems));
    }
}
