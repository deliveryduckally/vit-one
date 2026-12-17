package tk.therealsuji.vtopchennai.helpers;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.tabs.TabLayout;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.widgets.InfoCard;
import tk.therealsuji.vtopchennai.widgets.PerformanceCard;
import tk.therealsuji.vtopchennai.widgets.ProfileGroup;
import tk.therealsuji.vtopchennai.widgets.SpotlightGroup;

public final class LiquidGlassAppearance {
    public static final int PALETTE_BACKGROUND = 0;
    public static final int PALETTE_TEXT = 1;
    public static final int PALETTE_ACCENT = 2;

    private static final String BACKGROUND_DEFAULT_MIGRATED = "liquidGlassBlackBackgroundDefault";
    public static final int THEME_MODE_SYSTEM = 0;
    public static final int THEME_MODE_LIGHT = 1;
    public static final int THEME_MODE_DARK = 2;

    private static final String[] BACKGROUND_NAMES = {"Black", "Blue", "Slate", "Plum", "Forest"};
    private static final int[] BACKGROUND_COLORS = {
            Color.BLACK,
            Color.rgb(13, 24, 43),
            Color.rgb(34, 39, 49),
            Color.rgb(37, 22, 43),
            Color.rgb(16, 37, 31)
    };
    private static final int[] LIGHT_BACKGROUND_COLORS = {
            Color.WHITE,
            Color.rgb(235, 242, 255),
            Color.rgb(241, 243, 245),
            Color.rgb(250, 242, 252),
            Color.rgb(240, 249, 244)
    };

    private static final String[] TEXT_NAMES = {"White", "Blue", "Mint", "Cream", "Lilac"};
    private static final int[] TEXT_COLORS = {
            Color.rgb(245, 247, 252),
            Color.rgb(197, 226, 255),
            Color.rgb(195, 247, 222),
            Color.rgb(255, 232, 202),
            Color.rgb(231, 205, 255)
    };
    private static final int[] LIGHT_TEXT_COLORS = {
            Color.rgb(17, 19, 24),
            Color.rgb(15, 45, 85),
            Color.rgb(16, 65, 43),
            Color.rgb(72, 48, 24),
            Color.rgb(58, 42, 78)
    };

    private static final String[] ACCENT_NAMES = {"Green", "Blue", "Violet", "Rose", "Orange"};
    private static final int[] ACCENT_COLORS = {
            Color.rgb(26, 143, 69),
            Color.rgb(37, 99, 235),
            Color.rgb(126, 87, 194),
            Color.rgb(214, 69, 122),
            Color.rgb(229, 124, 35)
    };

    private LiquidGlassAppearance() {
    }

    public static String[] getPaletteNames(int palette) {
        if (palette == PALETTE_BACKGROUND) return BACKGROUND_NAMES.clone();
        if (palette == PALETTE_TEXT) return TEXT_NAMES.clone();
        return ACCENT_NAMES.clone();
    }

    public static int[] getPaletteColors(int palette) {
        if (palette == PALETTE_BACKGROUND) return BACKGROUND_COLORS.clone();
        if (palette == PALETTE_TEXT) return TEXT_COLORS.clone();
        return ACCENT_COLORS.clone();
    }

    public static int getSelectedIndex(Context context, int palette) {
        int count = getPaletteColors(palette).length;
        return Math.max(0, Math.min(getPreferences(context).getInt(getPreferenceKey(palette), 0), count - 1));
    }

    public static void saveSelection(Context context, int palette, int index) {
        String key = getPreferenceKey(palette);
        SharedPreferences.Editor editor = getPreferences(context).edit()
                .remove("appearance")
                .remove("amoledMode")
                .putInt(key, index);
        if (palette == PALETTE_BACKGROUND) {
            editor.putBoolean(BACKGROUND_DEFAULT_MIGRATED, true);
        }
        editor.apply();
    }

    public static int getBackgroundColor(Context context) {
        SharedPreferences preferences = getPreferences(context);
        if (!preferences.getBoolean(BACKGROUND_DEFAULT_MIGRATED, false)) {
            preferences.edit()
                    .putInt(getPreferenceKey(PALETTE_BACKGROUND), 0)
                    .putBoolean(BACKGROUND_DEFAULT_MIGRATED, true)
                    .apply();
        }
        int[] colors = isNight(context) ? BACKGROUND_COLORS : LIGHT_BACKGROUND_COLORS;
        return colors[getSelectedIndex(context, PALETTE_BACKGROUND)];
    }

    public static int getTextColor(Context context) {
        int[] colors = isNight(context) ? TEXT_COLORS : LIGHT_TEXT_COLORS;
        return colors[getSelectedIndex(context, PALETTE_TEXT)];
    }

    public static int getAccentColor(Context context) {
        return ACCENT_COLORS[getSelectedIndex(context, PALETTE_ACCENT)];
    }

    public static int getCardColor(Context context) {
        int background = getBackgroundColor(context);
        if (isNight(context)) {
            return ColorUtils.blendARGB(background, Color.WHITE, 0.07f);
        }
        return Color.WHITE;
    }

    public static int getBorderColor(Context context) {
        return ColorUtils.setAlphaComponent(
                isNight(context) ? Color.WHITE : Color.BLACK,
                isNight(context) ? 0x24 : 0x33
        );
    }

    public static int getOnAccentColor(Context context) {
        return getOnAccentColor(getAccentColor(context));
    }

    public static int getOnAccentColor(int accentColor) {
        return ColorUtils.calculateLuminance(accentColor) > 0.58 ? Color.BLACK : Color.WHITE;
    }

    public static int attendanceStatusColor(String statusValue) {
        String status = statusValue == null ? "" : statusValue.trim();
        String normalizedStatus = status.toLowerCase(java.util.Locale.ROOT)
                .replace("-", "")
                .replace(" ", "");

        int presentColor = 0xFF1A8F45;
        int absentColor = 0xFFD64545;
        int onDutyColor = Color.rgb(234, 179, 8);

        if (normalizedStatus.equals("present")) return presentColor;
        if (normalizedStatus.equals("absent")) return absentColor;
        if (normalizedStatus.equals("onduty") || normalizedStatus.equals("od")) return onDutyColor;
        return absentColor;
    }

    public static int percentageColor(int percentage) {
        int red = Color.rgb(239, 68, 68);
        int yellow = Color.rgb(234, 179, 8);
        int green = Color.rgb(34, 197, 94);
        float value = Math.max(0, Math.min(100, percentage));

        if (value < 75) return red;
        if (value < 85) return ColorUtils.blendARGB(red, yellow, (value - 75) / 10f);
        if (value < 100) return ColorUtils.blendARGB(yellow, green, (value - 85) / 15f);
        return green;
    }

    public static boolean isNight(Context context) {
        int mode = androidx.appcompat.app.AppCompatDelegate.getDefaultNightMode();
        if (mode == androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES) return true;
        if (mode == androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO) return false;

        Context applicationContext = context == null ? null : context.getApplicationContext();
        if (applicationContext == null) return false;
        int currentNightMode = applicationContext.getResources().getConfiguration().uiMode &
                android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return currentNightMode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    public static int getThemeMode(Context context) {
        String value = getPreferences(context).getString("themeMode", "system");
        if ("light".equals(value)) return THEME_MODE_LIGHT;
        if ("dark".equals(value)) return THEME_MODE_DARK;
        return THEME_MODE_SYSTEM;
    }

    public static void setThemeMode(Context context, int themeMode) {
        String value = themeMode == THEME_MODE_LIGHT ? "light" : (themeMode == THEME_MODE_DARK ? "dark" : "system");
        getPreferences(context).edit().putString("themeMode", value).apply();
        applyThemeMode(context);
    }

    public static void applyThemeMode(Context context) {
        int themeMode = getThemeMode(context);
        int nightMode = androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        if (themeMode == THEME_MODE_LIGHT) nightMode = androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO;
        if (themeMode == THEME_MODE_DARK) nightMode = androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES;
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(nightMode);
    }

    public static void applyNavigation(
            Activity activity,
            BottomNavigationView navigation,
            LinearLayout customNavigation
    ) {
        int background = getBackgroundColor(activity);
        navigation.setVisibility(View.INVISIBLE);
        customNavigation.setOrientation(LinearLayout.HORIZONTAL);
        customNavigation.setGravity(Gravity.CENTER);
        customNavigation.setBackground(createNavigationGlassSurface(activity, dp(activity, 32)));
        customNavigation.setElevation(dp(activity, 14));
        customNavigation.setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 6), dp(activity, 4));
        customNavigation.removeAllViews();

        for (int i = 0; i < navigation.getMenu().size(); i++) {
            android.view.MenuItem menuItem = navigation.getMenu().getItem(i);
            int itemId = menuItem.getItemId();

            LinearLayout item = new LinearLayout(activity);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setClickable(true);
            item.setFocusable(true);
            item.setContentDescription(menuItem.getTitle());
            item.setTag(itemId);

            FrameLayout iconContainer = new FrameLayout(activity);
            ImageView icon = new ImageView(activity);
            icon.setImageDrawable(menuItem.getIcon());
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setLayoutParams(new FrameLayout.LayoutParams(dp(activity, 24), dp(activity, 24), Gravity.CENTER));
            iconContainer.addView(icon);

            TextView badge = new TextView(activity);
            badge.setTextColor(getOnAccentColor(activity));
            badge.setTextSize(9);
            badge.setGravity(Gravity.CENTER);
            badge.setTypeface(null, android.graphics.Typeface.BOLD);
            badge.setMinWidth(dp(activity, 16));
            badge.setMinHeight(dp(activity, 16));
            badge.setPadding(dp(activity, 3), 0, dp(activity, 3), 0);
            badge.setBackground(createBadgeBackground(activity));
            badge.setVisibility(View.GONE);
            FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(activity, 16),
                    Gravity.TOP | Gravity.END
            );
            iconContainer.addView(badge, badgeParams);
            iconContainer.setTag(badge);

            LinearLayout.LayoutParams iconContainerParams = new LinearLayout.LayoutParams(
                    dp(activity, 28),
                    dp(activity, 26)
            );
            item.addView(iconContainer, iconContainerParams);

            TextView label = new TextView(activity);
            label.setText(menuItem.getTitle());
            label.setTextSize(12);
            label.setSingleLine(true);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            labelParams.topMargin = dp(activity, 3);
            item.addView(label, labelParams);

            customNavigation.addView(item, new LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    1
            ));
            item.setOnClickListener(view -> navigation.setSelectedItemId(itemId));
        }

        updateNavigationSelection(activity, customNavigation, navigation.getSelectedItemId());

        activity.getWindow().setStatusBarColor(background);
        activity.getWindow().setNavigationBarColor(background);
        WindowInsetsControllerCompat insetsController =
                new WindowInsetsControllerCompat(activity.getWindow(), activity.getWindow().getDecorView());
        boolean lightBackground = ColorUtils.calculateLuminance(background) > 0.5;
        insetsController.setAppearanceLightStatusBars(lightBackground);
        insetsController.setAppearanceLightNavigationBars(lightBackground);
        activity.getWindow().getDecorView().setBackgroundColor(background);
    }

    public static void updateNavigationSelection(Context context, LinearLayout navigation, int selectedItemId) {
        int accent = getAccentColor(context);
        int textColor = getTextColor(context);
        for (int i = 0; i < navigation.getChildCount(); i++) {
            View item = navigation.getChildAt(i);
            boolean selected = item.getTag() instanceof Integer && (int) item.getTag() == selectedItemId;
            item.setSelected(selected);
            item.setBackground(createNavigationItemBackground(context, selected));

            if (item instanceof ViewGroup) {
                ViewGroup content = (ViewGroup) item;
                if (content.getChildCount() >= 2 && content.getChildAt(0) instanceof FrameLayout) {
                    FrameLayout iconContainer = (FrameLayout) content.getChildAt(0);
                    if (iconContainer.getChildCount() > 0 && iconContainer.getChildAt(0) instanceof ImageView) {
                        ((ImageView) iconContainer.getChildAt(0)).setImageTintList(ColorStateList.valueOf(
                                selected ? accent : ColorUtils.setAlphaComponent(textColor, 0xB0)
                        ));
                    }

                    if (iconContainer.getTag() instanceof TextView) {
                        TextView badge = (TextView) iconContainer.getTag();
                        badge.bringToFront();
                    }

                    if (content.getChildAt(1) instanceof TextView) {
                        ((TextView) content.getChildAt(1)).setTextColor(
                                selected ? accent : ColorUtils.setAlphaComponent(textColor, 0xB0)
                        );
                    }
                }
            }
        }
    }

    public static void updateNavigationBadge(LinearLayout navigation, int itemId, int count) {
        for (int i = 0; i < navigation.getChildCount(); i++) {
            View item = navigation.getChildAt(i);
            if (!(item.getTag() instanceof Integer) || (int) item.getTag() != itemId ||
                    !(item instanceof ViewGroup) || ((ViewGroup) item).getChildCount() == 0) {
                continue;
            }

            View iconContainer = ((ViewGroup) item).getChildAt(0);
            if (!(iconContainer.getTag() instanceof TextView)) {
                return;
            }

            TextView badge = (TextView) iconContainer.getTag();
            badge.setText(count > 99 ? "99+" : String.valueOf(count));
            badge.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
            return;
        }
    }

    public static void applyToDialog(Context context, AlertDialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }

        int accentColor = getAccentColor(context);
        int textColor = getTextColor(context);

        window.setBackgroundDrawable(createGlassSurface(context, dp(context, 28)));
        window.setDimAmount(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? 0.24f : 0.46f);
        window.setElevation(dp(context, 16));
        applyDialogTextColor(window.getDecorView(), textColor);
        applyCompoundButtonColors(context, window.getDecorView());
        styleDialogTitle(context, window.getDecorView(), textColor);
        styleDialogMessage(context, window.getDecorView(), textColor);

        View titleDivider = window.getDecorView().findViewById(androidx.appcompat.R.id.titleDividerNoCustom);
        if (titleDivider != null) {
            titleDivider.setVisibility(View.GONE);
        }

        ListView list = dialog.getListView();
        if (list != null) {
            list.setBackgroundColor(Color.TRANSPARENT);
            list.setDivider(null);
            list.setDividerHeight(0);
            list.setSelector(android.R.color.transparent);
            list.setClipToPadding(false);
            int listPadding = dp(context, 4);
            int listBottomPadding = listPadding + dp(context, 4);
            list.setPadding(listPadding, listPadding, listPadding, listBottomPadding);
            list.post(() -> {
                applyDialogTextColor(list, getTextColor(context));
                applyCompoundButtonColors(context, list);
                list.invalidateViews();
            });
        }

        for (int buttonType : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button button = dialog.getButton(buttonType);
            if (button != null) {
                button.setTextColor(accentColor);
                button.setAllCaps(false);
                button.setTypeface(button.getTypeface(), android.graphics.Typeface.BOLD);
                button.setTextSize(14);
                int horizontalPadding = dp(context, 12);
                int verticalPadding = dp(context, 8);
                button.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding);
            }
        }
    }

    private static void styleDialogTitle(Context context, View decorView, int textColor) {
        TextView title = decorView.findViewById(androidx.appcompat.R.id.alertTitle);
        if (title == null) {
            return;
        }

        title.setTextColor(textColor);
        title.setTextSize(20);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setSingleLine(false);
        int horizontalPadding = dp(context, 24);
        int topPadding = dp(context, 4);
        int bottomPadding = dp(context, 8);
        title.setPadding(horizontalPadding, topPadding, horizontalPadding, bottomPadding);

        View titleTemplate = title.getRootView().findViewById(androidx.appcompat.R.id.title_template);
        if (titleTemplate != null) {
            titleTemplate.setPadding(
                    titleTemplate.getPaddingLeft(),
                    dp(context, 4),
                    titleTemplate.getPaddingRight(),
                    titleTemplate.getPaddingBottom()
            );
        }
    }

    private static void styleDialogMessage(Context context, View decorView, int textColor) {
        TextView message = decorView.findViewById(android.R.id.message);
        if (message == null) {
            return;
        }

        message.setTextColor(ColorUtils.setAlphaComponent(textColor, 0xCC));
        message.setTextSize(15);
        message.setLineSpacing(dp(context, 3), 1f);
    }

    public static void applyToBottomSheet(Context context, BottomSheetDialog dialog, View content) {
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setDimAmount(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? 0.24f : 0.46f);
        }

        View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            sheet.setBackgroundColor(Color.TRANSPARENT);
        }

        content.setBackground(createBottomSheetGlassSurface(context));
        applyToViewTreeRecursive(context, content);
    }

    public static void applyToActivity(Activity activity) {
        int background = getBackgroundColor(activity);
        Window window = activity.getWindow();

        window.setBackgroundDrawable(BackgroundImageHelper.createBackgroundDrawable(activity, background));
        window.setStatusBarColor(background);
        window.setNavigationBarColor(background);
        if (BackgroundImageHelper.hasBackgroundImage(activity)) {
            window.getDecorView().setBackgroundColor(Color.TRANSPARENT);
        } else {
            window.getDecorView().setBackgroundColor(background);
        }

        WindowInsetsControllerCompat insetsController =
                new WindowInsetsControllerCompat(window, window.getDecorView());
        boolean lightBackground = ColorUtils.calculateLuminance(background) > 0.5;
        insetsController.setAppearanceLightStatusBars(lightBackground);
        insetsController.setAppearanceLightNavigationBars(lightBackground);

        View root = activity.findViewById(android.R.id.content);
        if (root != null) {
            applyToViewTree(activity, root);
        }
    }

    public static void applyGlassSurface(Context context, View view) {
        view.setBackground(createGlassSurface(context));
        view.setElevation(0);
    }

    public static void applyToSwitch(Context context, com.google.android.material.materialswitch.MaterialSwitch toggle) {
        int accentColor = getAccentColor(context);
        int onAccentColor = getOnAccentColor(accentColor);
        int textColor = getTextColor(context);
        int borderColor = getBorderColor(context);

        ColorStateList thumbTint = checkedStateList(onAccentColor, ColorUtils.setAlphaComponent(textColor, 0xB0));
        ColorStateList trackTint = checkedStateList(
                accentColor,
                ColorUtils.setAlphaComponent(textColor, isNight(context) ? 0x28 : 0x18)
        );
        ColorStateList trackDecorationTint = checkedStateList(
                Color.TRANSPARENT,
                ColorUtils.setAlphaComponent(
                        isNight(context) ? Color.WHITE : Color.BLACK,
                        isNight(context) ? 0x40 : 0x50
                )
        );
        ColorStateList thumbIconTint = checkedStateList(accentColor, Color.TRANSPARENT);

        toggle.setThumbTintList(thumbTint);
        toggle.setTrackTintList(trackTint);
        toggle.setTrackDecorationTintList(trackDecorationTint);
        toggle.setThumbIconTintList(thumbIconTint);
        toggle.setButtonTintList(checkedStateList(accentColor, borderColor));
    }

    public static void applyAccentButton(Context context, View view, @androidx.annotation.Nullable TextView label) {
        // Material/AppCompat Buttons carry the theme's light-purple backgroundTint,
        // which is composited over our ripple and overrides the accent color.
        if (view instanceof Button) {
            ((Button) view).setBackgroundTintList(null);
        }
        int accentColor = getAccentColor(context);
        int onAccentColor = getOnAccentColor(accentColor);

        GradientDrawable content = new GradientDrawable();
        content.setColor(accentColor);
        content.setCornerRadius(dp(context, 12));
        view.setBackground(new RippleDrawable(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(onAccentColor, 0x24)),
                content,
                null
        ));
        view.setElevation(0);

        if (label != null) {
            label.setTextColor(onAccentColor);
        }
    }

    public static void applySecondaryButton(Context context, View view, @androidx.annotation.Nullable TextView label) {
        // See applyAccentButton: clear Material's default purple button tint.
        if (view instanceof Button) {
            ((Button) view).setBackgroundTintList(null);
        }
        int textColor = getTextColor(context);
        GradientDrawable content = new GradientDrawable();
        content.setColor(getCardColor(context));
        content.setCornerRadius(dp(context, 12));
        content.setStroke(dp(context, 1), getBorderColor(context));
        view.setBackground(new RippleDrawable(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(textColor, 0x24)),
                content,
                null
        ));
        view.setElevation(0);
        if (label != null) {
            label.setTextColor(textColor);
        }
    }

    public static void applyToViewTree(Context context, View view) {
        applyToViewTree(context, view, true);
    }

    public static void applyToViewTree(Context context, View view, boolean paintRootBackground) {
        if (paintRootBackground) {
            applyRootBackground(context, view);
        } else {
            view.setBackgroundColor(Color.TRANSPARENT);
        }
        applyToViewTreeRecursive(context, view);
    }

    private static void applyRootBackground(Context context, View view) {
        view.setBackground(BackgroundImageHelper.createBackgroundDrawable(context, getBackgroundColor(context)));
    }

    private static void applyToViewTreeRecursive(Context context, View view) {
        int textColor = getTextColor(context);
        int accentColor = getAccentColor(context);

        if (view instanceof TextView
                && view.getId() != R.id.text_view_attendance_percentage
                && view.getId() != R.id.text_view_attendance
                && view.getId() != R.id.text_view_attendance_status
                && view.getId() != R.id.info_card_supporting_button
                && view.getId() != R.id.marks_subject_name
                && view.getId() != R.id.calendar_day_number
                && view.getId() != R.id.calendar_day_dot
                && view.getId() != R.id.button_check_attendance) {
            ((TextView) view).setTextColor(textColor);
        }

        if (view instanceof TextView && view.getId() == R.id.info_card_supporting_button) {
            ((TextView) view).setTextColor(view.isClickable() ? accentColor : textColor);
        }

        if (view instanceof TextView && view.getId() == R.id.marks_subject_name) {
            ((TextView) view).setTextColor(accentColor);
        }

        if (view instanceof TextView && view.getId() == R.id.button_check_attendance) {
            applyAccentButton(context, view, (TextView) view);
        }

        if (view instanceof com.google.android.material.materialswitch.MaterialSwitch) {
            applyToSwitch(context, (com.google.android.material.materialswitch.MaterialSwitch) view);
        } else if (view instanceof CompoundButton) {
            ((CompoundButton) view).setButtonTintList(ColorStateList.valueOf(accentColor));
        }

        if (view instanceof TabLayout) {
            TabLayout tabs = (TabLayout) view;
            tabs.setTabTextColors(ColorUtils.setAlphaComponent(textColor, 0x99), accentColor);
            tabs.setSelectedTabIndicator(null);
            tabs.setBackgroundColor(Color.TRANSPARENT);
        }

        if (view instanceof MaterialCardView) {
            MaterialCardView card = (MaterialCardView) view;
            view.setBackground(createGlassSurface(context));
            card.setCardBackgroundColor(Color.TRANSPARENT);
            card.setStrokeWidth(0);
            card.setCardElevation(0);
        } else if (view instanceof Chip) {
            Chip chip = (Chip) view;
            chip.setChipBackgroundColor(ColorStateList.valueOf(
                    ColorUtils.setAlphaComponent(accentColor, 0x12)
            ));
            chip.setChipStrokeColor(ColorStateList.valueOf(getBorderColor(context)));
            chip.setChipStrokeWidth(dp(context, 1));
            chip.setChipIconTint(ColorStateList.valueOf(accentColor));
            chip.setTextColor(textColor);
        } else if (view instanceof InfoCard) {
            view.setBackground(createGlassSurface(context, dp(context, 28)));
            view.setElevation(0);
        } else if (view instanceof PerformanceCard) {
            view.setBackground(createGlassSurface(context));
            view.setElevation(0);
        } else if (view instanceof SpotlightGroup) {
            view.setBackground(createGlassSurface(context));
            view.setElevation(0);
        } else if (view instanceof AppBarLayout) {
            view.setBackgroundColor(BackgroundImageHelper.hasBackgroundImage(context)
                    ? Color.TRANSPARENT
                    : getBackgroundColor(context));
        } else if (view instanceof ProfileGroup) {
            view.setBackground(createGlassSurface(context));
            view.setElevation(0);
        }

        if (view instanceof ProgressBar
                && view.getId() != R.id.progress_bar_timetable
                && view.getId() != R.id.progress_bar_attendance_percentage
                && view.getId() != R.id.progress_bar_attendance) {
            ProgressBar progressBar = (ProgressBar) view;
            ColorStateList accentTint = ColorStateList.valueOf(accentColor);
            if (progressBar.isIndeterminate()) {
                progressBar.setIndeterminateTintList(accentTint);
            } else {
                progressBar.setProgressTintList(accentTint);
                progressBar.setProgressBackgroundTintList(
                        ColorStateList.valueOf(ColorUtils.setAlphaComponent(textColor, 0x18))
                );
            }
        }

        if (view instanceof ImageView && view.getId() == R.id.image_view_profile) {
            ProfileImageHelper.applyToView(context, (ImageView) view);
        } else if (view instanceof ImageView && (
                view.getId() == R.id.image_view_icon ||
                        view.getId() == R.id.image_view_course_type ||
                        view.getId() == R.id.image_button_back
        )) {
            ((ImageView) view).setImageTintList(ColorStateList.valueOf(accentColor));
        }

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            if (group instanceof RecyclerView) {
                ((RecyclerView) group).addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
                    @Override
                    public void onChildViewAttachedToWindow(@androidx.annotation.NonNull View child) {
                        applyToViewTreeRecursive(context, child);
                    }

                    @Override
                    public void onChildViewDetachedFromWindow(@androidx.annotation.NonNull View child) {
                    }
                });
            }
            for (int i = 0; i < group.getChildCount(); ++i) {
                applyToViewTreeRecursive(context, group.getChildAt(i));
            }
        }
    }

    public static android.graphics.drawable.Drawable createGlassSurface(Context context) {
        return createGlassSurface(context, dp(context, 26));
    }

    public static android.graphics.drawable.Drawable createDialogOptionBackground(Context context, boolean selected) {
        int accentColor = getAccentColor(context);
        int cornerRadius = dp(context, 14);
        int insetHorizontal = dp(context, 8);
        int insetVertical = dp(context, 4);

        android.graphics.drawable.Drawable content = null;
        if (selected) {
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(ColorUtils.setAlphaComponent(accentColor, 0x1F));
            shape.setCornerRadius(cornerRadius);
            shape.setStroke(dp(context, 1), ColorUtils.setAlphaComponent(accentColor, 0x3D));
            content = new InsetDrawable(shape, insetHorizontal, insetVertical, insetHorizontal, insetVertical);
        }

        GradientDrawable maskShape = new GradientDrawable();
        maskShape.setColor(Color.WHITE);
        maskShape.setCornerRadius(cornerRadius);
        android.graphics.drawable.Drawable mask =
                new InsetDrawable(maskShape, insetHorizontal, insetVertical, insetHorizontal, insetVertical);

        return new RippleDrawable(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(accentColor, 0x3A)),
                content,
                mask
        );
    }

    private static GradientDrawable createNavigationGlassSurface(Context context, int cornerRadius) {
        GradientDrawable navigation = new GradientDrawable();
        navigation.setColor(getCardColor(context));
        navigation.setCornerRadius(cornerRadius);
        navigation.setStroke(dp(context, 1), getBorderColor(context));
        return navigation;
    }

    private static GradientDrawable createBottomSheetGlassSurface(Context context) {
        GradientDrawable sheet = new GradientDrawable();
        sheet.setColor(getCardColor(context));
        sheet.setStroke(dp(context, 1), getBorderColor(context));
        float radius = dp(context, 24);
        sheet.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        return sheet;
    }

    private static RippleDrawable createNavigationItemBackground(Context context, boolean selected) {
        int accent = getAccentColor(context);
        InsetDrawable selectedBackground = null;
        if (selected) {
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(ColorUtils.setAlphaComponent(accent, 0x28));
            shape.setCornerRadius(dp(context, 22));
            shape.setStroke(dp(context, 1), ColorUtils.setAlphaComponent(accent, 0x36));
            int horizontalInset = dp(context, 4);
            int verticalInset = dp(context, 4);
            selectedBackground = new InsetDrawable(shape, horizontalInset, verticalInset, horizontalInset, verticalInset);
        }
        return new RippleDrawable(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 0x3A)),
                selectedBackground,
                null
        );
    }

    private static GradientDrawable createBadgeBackground(Context context) {
        GradientDrawable badge = new GradientDrawable();
        badge.setShape(GradientDrawable.OVAL);
        badge.setColor(getAccentColor(context));
        return badge;
    }

    private static GradientDrawable createGlassSurface(Context context, int cornerRadius) {
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(getCardColor(context));
        surface.setCornerRadius(cornerRadius);
        surface.setStroke(dp(context, 1), getBorderColor(context));
        return surface;
    }

    private static void applyCompoundButtonColors(Context context, View view) {
        if (view instanceof com.google.android.material.materialswitch.MaterialSwitch) {
            applyToSwitch(context, (com.google.android.material.materialswitch.MaterialSwitch) view);
        } else if (view instanceof CompoundButton) {
            ((CompoundButton) view).setButtonTintList(ColorStateList.valueOf(getAccentColor(context)));
        }

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); ++i) {
                applyCompoundButtonColors(context, group.getChildAt(i));
            }
        }
    }

    private static void applyDialogTextColor(View view, int textColor) {
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(textColor);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); ++i) {
                applyDialogTextColor(group.getChildAt(i), textColor);
            }
        }
    }

    private static ColorStateList checkedStateList(int checkedColor, int uncheckedColor) {
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        int[] colors = new int[]{checkedColor, uncheckedColor};
        return new ColorStateList(states, colors);
    }

    private static ColorStateList createNavigationTint(int textColor, int accentColor) {
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        int[] colors = new int[]{
                accentColor,
                ColorUtils.setAlphaComponent(textColor, 0xB0)
        };
        return new ColorStateList(states, colors);
    }

    private static String getPreferenceKey(int palette) {
        if (palette == PALETTE_BACKGROUND) return "liquidGlassBackground";
        if (palette == PALETTE_TEXT) return "liquidGlassText";
        return "liquidGlassAccent";
    }

    private static SharedPreferences getPreferences(Context context) {
        return SettingsRepository.getSharedPreferences(context);
    }

    private static int dp(Context context, float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density);
    }
}
