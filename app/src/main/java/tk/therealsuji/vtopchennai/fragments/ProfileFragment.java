package tk.therealsuji.vtopchennai.fragments;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.analytics.FirebaseAnalytics;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.activities.LoginActivity;
import tk.therealsuji.vtopchennai.adapters.ProfileGroupAdapter;
import tk.therealsuji.vtopchennai.helpers.BackgroundImageHelper;
import tk.therealsuji.vtopchennai.helpers.ImageCropDialog;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.helpers.SettingsRepository;

public class ProfileFragment extends Fragment {
    private TextView semesterValueView;
    private final ActivityResultLauncher<String[]> backgroundImagePicker;

    /*
        User Related Profile Items
     */
    private final ItemData[] personalProfileItems = {
            new ItemData(
                    R.drawable.ic_exams,
                    R.string.exam_schedule,
                    context -> SettingsRepository.openViewPagerFragment(
                            (FragmentActivity) context,
                            R.string.exam_schedule,
                            ViewPagerFragment.TYPE_EXAMS
                    ),
                    null
            ),
            new ItemData(
                    R.drawable.ic_staff,
                    R.string.staff,
                    context -> SettingsRepository.openViewPagerFragment(
                            (FragmentActivity) context,
                            R.string.staff,
                            ViewPagerFragment.TYPE_STAFF
                    ),
                    null
            ),
            new ItemData(
                    R.drawable.ic_sync,
                    R.string.sync_data,
                    context -> getParentFragmentManager().setFragmentResult("syncData", new Bundle()),
                    profileItem -> {
                        ProgressBar progressBar = new ProgressBar(profileItem.getContext());
                        int accentColor = LiquidGlassAppearance.getAccentColor(profileItem.getContext());
                        ColorStateList accentTint = ColorStateList.valueOf(accentColor);
                        progressBar.setIndeterminateTintList(accentTint);
                        progressBar.setProgressTintList(accentTint);
                        progressBar.setProgressBackgroundTintList(
                                ColorStateList.valueOf(androidx.core.graphics.ColorUtils.setAlphaComponent(accentColor, 0x30))
                        );

                        RelativeLayout extraContainer = profileItem.findViewById(R.id.relative_layout_extra_container);
                        extraContainer.addView(progressBar);

                        getParentFragmentManager().setFragmentResultListener("syncDataState", this, (requestKey, result) -> {
                            if (result.getBoolean("isLoading")) {
                                profileItem.setEnabled(false);
                                extraContainer.setVisibility(View.VISIBLE);
                            } else {
                                profileItem.setEnabled(true);
                                extraContainer.setVisibility(View.GONE);
                            }
                        });
                    }
            ),
            new ItemData(
                    R.drawable.ic_timetable,
                    R.string.semester,
                    this::showSemesterDialog,
                    profileItem -> {
                        TextView semesterValue = profileItem.findViewById(R.id.text_view_subtitle);
                        semesterValue.setSingleLine(true);
                        semesterValue.setEllipsize(TextUtils.TruncateAt.END);
                        semesterValue.setTextSize(14);
                        semesterValue.setVisibility(View.VISIBLE);
                        semesterValueView = semesterValue;
                        updateSemesterLabel();
                    }
            )
    };

    /*
        Application Related Profile Items
     */
    private final ItemData[] applicationProfileItems = {
             new ItemData(
                     R.drawable.ic_appearance,
                     R.string.appearance,
                     this::showAppearanceDialog,
                     null
             ),
            new ItemData(
                    R.drawable.ic_appearance,
                    R.string.background_image,
                    this::showBackgroundImageDialog,
                    null
            ),
            new ItemData(
                    R.drawable.ic_performance,
                    R.string.show_cgpa,
                    context -> {},
                    profileItem -> {
                        SharedPreferences sharedPreferences = SettingsRepository.getSharedPreferences(profileItem.getContext());

                        com.google.android.material.materialswitch.MaterialSwitch toggle =
                                new com.google.android.material.materialswitch.MaterialSwitch(profileItem.getContext());
                        toggle.setChecked(sharedPreferences.getBoolean("showCgpa", true));
                        toggle.setClickable(false);
                        toggle.setFocusable(false);
                        LiquidGlassAppearance.applyToSwitch(profileItem.getContext(), toggle);

                        RelativeLayout extraContainer = profileItem.findViewById(R.id.relative_layout_extra_container);
                        extraContainer.setVisibility(View.VISIBLE);
                        extraContainer.addView(toggle, new RelativeLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                        ));

                        profileItem.setOnClickListener(view -> {
                            boolean showCgpa = !toggle.isChecked();
                            toggle.setChecked(showCgpa);
                            sharedPreferences.edit().putBoolean("showCgpa", showCgpa).apply();

                            Activity activity = (Activity) profileItem.getContext();
                            activity.recreate();
                        });
                    }
            ),
            new ItemData(
                    R.drawable.ic_notifications,
                    R.string.notifications,
                    context -> {
                        Intent intent = new Intent();
                        intent.setAction("android.settings.APP_NOTIFICATION_SETTINGS");
                        intent.putExtra("app_package", context.getPackageName());
                        intent.putExtra("app_uid", context.getApplicationInfo().uid);
                        intent.putExtra("android.provider.extra.APP_PACKAGE", context.getPackageName());

                        context.startActivity(intent);
                    },
                    null
            ),
            new ItemData(
                    R.drawable.ic_sign_out,
                    R.string.sign_out,
                    context -> {
                        AlertDialog signOutDialog = new MaterialAlertDialogBuilder(context)
                                .setMessage(R.string.sign_out_text)
                                .setNegativeButton(R.string.cancel, (dialogInterface, i) -> dialogInterface.cancel())
                                .setPositiveButton(R.string.sign_out, (dialogInterface, i) -> {
                                    SettingsRepository.signOut(context);
                                    context.startActivity(new Intent(context, LoginActivity.class));
                                    ((Activity) context).finish();
                                })
                                .setTitle(R.string.sign_out)
                                .create();

                        showGlassDialog(context, signOutDialog);
                    },
                    null)
    };

    private void showBackgroundImageDialog(Context context) {
        View content = LayoutInflater.from(context).inflate(R.layout.layout_dialog_background_image, null, false);
        View uploadArea = content.findViewById(R.id.button_upload_background_image);
        View uploadCard = content.findViewById(R.id.upload_card);
        ImageView uploadIcon = content.findViewById(R.id.image_view_upload_icon);
        TextView uploadLabel = content.findViewById(R.id.text_view_upload_label);
        com.google.android.material.materialswitch.MaterialSwitch backgroundToggle =
                content.findViewById(R.id.switch_background_image);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.background_image)
                .setView(content)
                .create();

        View.OnClickListener pickImageListener = view -> {
            dialog.dismiss();
            backgroundImagePicker.launch(new String[]{"image/*"});
        };
        uploadArea.setOnClickListener(pickImageListener);
        if (uploadCard != null) {
            uploadCard.setOnClickListener(view -> uploadArea.performClick());
        }

        int accentColor = LiquidGlassAppearance.getAccentColor(context);
        if (uploadIcon != null) {
            uploadIcon.setImageTintList(ColorStateList.valueOf(accentColor));
        }
        if (uploadLabel != null) {
            uploadLabel.setTextColor(accentColor);
        }

        if (backgroundToggle != null) {
            backgroundToggle.setChecked(BackgroundImageHelper.isBackgroundImageEnabled(context));
            backgroundToggle.setOnCheckedChangeListener((button, checked) -> {
                BackgroundImageHelper.setBackgroundImageEnabled(context, checked);
                Activity activity = (Activity) context;
                activity.recreate();
            });
            LiquidGlassAppearance.applyToSwitch(context, backgroundToggle);
        }

        showGlassDialog(context, dialog);
    }

    private void showAppearanceDialog(Context context) {
        String[] options = {
                context.getString(R.string.theme_mode),
                context.getString(R.string.background_color),
                context.getString(R.string.text_color),
                context.getString(R.string.accent_color)
        };

        BorderedOptionAdapter optionsAdapter = new BorderedOptionAdapter(context, options);

        AlertDialog appearanceDialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.appearance)
                .setAdapter(optionsAdapter, (dialog, index) -> {
                    if (index == 0) {
                        showThemeModeDialog(context);
                    } else {
                        showColorPalette(context, index - 1);
                    }
                })
                .create();
        showGlassDialog(context, appearanceDialog);
    }

    private void showThemeModeDialog(Context context) {
        String[] options = {
                context.getString(R.string.theme_mode_system),
                context.getString(R.string.theme_mode_light),
                context.getString(R.string.theme_mode_dark)
        };
        int selected = LiquidGlassAppearance.getThemeMode(context);

        AlertDialog themeModeDialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.theme_mode)
                .setSingleChoiceItems(
                        new ChoiceOptionAdapter(context, options),
                        selected,
                        (dialog, index) -> {
                    LiquidGlassAppearance.setThemeMode(context, index);
                    dialog.dismiss();
                    ((Activity) context).recreate();
                })
                .create();
        showGlassDialog(context, themeModeDialog);
    }

    private void showColorPalette(Context context, int palette) {
        String[] names = LiquidGlassAppearance.getPaletteNames(palette);
        int selected = LiquidGlassAppearance.getSelectedIndex(context, palette);
        int title = palette == LiquidGlassAppearance.PALETTE_BACKGROUND ? R.string.choose_background_color :
                (palette == LiquidGlassAppearance.PALETTE_TEXT ? R.string.choose_text_color : R.string.choose_accent_color);

        AlertDialog paletteDialog = new MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setSingleChoiceItems(
                        new ChoiceOptionAdapter(context, names),
                        selected,
                        (dialog, index) -> {
                            LiquidGlassAppearance.saveSelection(context, palette, index);
                            dialog.dismiss();
                            ((Activity) context).recreate();
                        })
                .create();
        showGlassDialog(context, paletteDialog);
    }

    private void showGlassDialog(Context context, AlertDialog dialog) {
        dialog.show();
        LiquidGlassAppearance.applyToDialog(context, dialog);
    }

    private final ItemData[][] profileItems = {
            personalProfileItems,
            applicationProfileItems
    };

    private final int[] profileGroups = {
            R.string.personal,
            R.string.application
    };

    public ProfileFragment() {
        this.backgroundImagePicker = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                this::onBackgroundImagePicked
        );
    }

    private void onBackgroundImagePicked(android.net.Uri uri) {
        if (uri == null) {
            return;
        }

        Context context = requireContext();
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int outputWidth = Math.max(1, metrics.widthPixels);
        int outputHeight = Math.max(1, metrics.heightPixels);

        ImageCropDialog.show(
                context,
                uri,
                outputWidth,
                outputHeight,
                sourceRegion -> {
                    try {
                        BackgroundImageHelper.setBackgroundImage(context, uri, sourceRegion);
                        BackgroundImageHelper.setBackgroundImageEnabled(context, true);
                        if (isAdded()) {
                            requireActivity().recreate();
                        }
                        Toast.makeText(context, R.string.background_image_uploaded, Toast.LENGTH_SHORT).show();
                    } catch (BackgroundImageHelper.BackgroundImageException e) {
                        String message = e.getMessage();
                        Toast.makeText(
                                context,
                                message == null || message.isEmpty() ? getString(R.string.background_image_failed) : message,
                                Toast.LENGTH_LONG
                        ).show();
                    }
                },
                message -> Toast.makeText(
                        context,
                        message == null || message.isEmpty() ? getString(R.string.background_image_failed) : message,
                        Toast.LENGTH_LONG
                ).show()
        );
    }

    @Override
    public void onResume() {
        super.onResume();
        updateSemesterLabel();
        getParentFragmentManager().setFragmentResultListener("semesterOptionsUpdated", this, (requestKey, result) -> updateSemesterLabel());

        // Firebase Analytics Logging
        Bundle bundle = new Bundle();
        bundle.putString(FirebaseAnalytics.Param.SCREEN_CLASS, "ProfileFragment");
        bundle.putString(FirebaseAnalytics.Param.SCREEN_NAME, "Profile");
        FirebaseAnalytics.getInstance(this.requireContext()).logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, bundle);

        getParentFragmentManager().setFragmentResultListener("launchSubFragment", this, (requestKey, result) -> {
            String subFragment = result.getString("subFragment");

            if (subFragment.equals("ExamSchedule")) {
                SettingsRepository.openViewPagerFragment(
                        requireActivity(),
                        R.string.exam_schedule,
                        ViewPagerFragment.TYPE_EXAMS
                );
            }
        });
    }

    private void updateSemesterLabel() {
        if (semesterValueView == null || !isAdded()) {
            return;
        }

        SharedPreferences sharedPreferences = SettingsRepository.getSharedPreferences(requireContext());
        String semester = sharedPreferences.getString("semester", null);
        if (semester == null) {
            semesterValueView.setText(R.string.semester_not_loaded);
        } else {
            semesterValueView.setText(semester);
        }
    }

    private void showSemesterDialog(Context context) {
        SharedPreferences sharedPreferences = SettingsRepository.getSharedPreferences(context);
        List<String> semesters = new ArrayList<>();

        try {
            JSONArray semesterOptions = new JSONArray(sharedPreferences.getString("semesterOptions", "[]"));
            for (int i = 0; i < semesterOptions.length(); ++i) {
                semesters.add(semesterOptions.getString(i));
            }
        } catch (JSONException e) {
            Toast.makeText(context, "Could not load semesters: " + e.getLocalizedMessage(), Toast.LENGTH_LONG).show();
            return;
        }

        if (semesters.isEmpty()) {
            Toast.makeText(context, R.string.semester_not_loaded, Toast.LENGTH_SHORT).show();
            return;
        }

        String[] semesterNames = semesters.toArray(new String[0]);
        int selectedIndex = Arrays.asList(semesterNames).indexOf(sharedPreferences.getString("semester", null));
        if (selectedIndex < 0) {
            selectedIndex = 0;
        }

        AlertDialog semesterDialog = new MaterialAlertDialogBuilder(context)
                .setSingleChoiceItems(new ChoiceOptionAdapter(context, semesterNames), selectedIndex, (dialogInterface, index) -> {
                    sharedPreferences.edit().putString("semester", semesterNames[index]).apply();
                    updateSemesterLabel();
                    dialogInterface.dismiss();
                })
                .setTitle(R.string.select_semester)
                .create();
        showGlassDialog(context, semesterDialog);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View profileFragment = inflater.inflate(R.layout.fragment_profile, container, false);

        View appBarLayout = profileFragment.findViewById(R.id.app_bar);
        View profileView = profileFragment.findViewById(R.id.nested_scroll_view_profile);

        getParentFragmentManager().setFragmentResultListener("customInsets", this, (requestKey, result) -> {
            int systemWindowInsetLeft = result.getInt("systemWindowInsetLeft");
            int systemWindowInsetTop = result.getInt("systemWindowInsetTop");
            int systemWindowInsetRight = result.getInt("systemWindowInsetRight");
            int bottomNavigationHeight = result.getInt("bottomNavigationHeight");
            float pixelDensity = getResources().getDisplayMetrics().density;

            appBarLayout.setPadding(
                    systemWindowInsetLeft,
                    systemWindowInsetTop,
                    systemWindowInsetRight,
                    0
            );

            profileView.setPaddingRelative(
                    systemWindowInsetLeft,
                    0,
                    systemWindowInsetRight,
                    (int) (bottomNavigationHeight + 20 * pixelDensity)
            );

            // Only one listener can be added per requestKey, so we create a duplicate
            getParentFragmentManager().setFragmentResult("customInsets2", result);
        });

        RecyclerView profileGroups = profileFragment.findViewById(R.id.recycler_view_profile_groups);
        profileGroups.setAdapter(new ProfileGroupAdapter(this.profileGroups, this.profileItems));

        return profileFragment;
    }

    private static class ChoiceOptionAdapter extends ArrayAdapter<String> {
        ChoiceOptionAdapter(Context context, String[] options) {
            super(context, R.layout.layout_dialog_option_compact_choice, android.R.id.text1, options);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            android.widget.CheckedTextView view = (android.widget.CheckedTextView) super.getView(position, convertView, parent);
            Context context = view.getContext();
            boolean checked = view.isChecked();

            if (checked) {
                view.setCheckMarkDrawable(R.drawable.ic_done);
            } else {
                view.setCheckMarkDrawable((android.graphics.drawable.Drawable) null);
            }
            view.setCheckMarkTintList(ColorStateList.valueOf(LiquidGlassAppearance.getAccentColor(context)));
            view.setTextColor(LiquidGlassAppearance.getTextColor(context));
            view.setBackground(LiquidGlassAppearance.createDialogOptionBackground(context, checked));
            return view;
        }
    }

    private static class BorderedOptionAdapter extends ArrayAdapter<String> {
        BorderedOptionAdapter(Context context, String[] options) {
            super(context, R.layout.layout_dialog_option_bordered, R.id.text_view_dialog_option, options);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = super.getView(position, convertView, parent);
            View container = view.findViewById(R.id.dialog_option_container);
            TextView label = view.findViewById(R.id.text_view_dialog_option);
            ImageView trailing = view.findViewById(R.id.image_view_dialog_option_trailing);
            int accentColor = LiquidGlassAppearance.getAccentColor(view.getContext());

            if (container != null) {
                container.setBackground(LiquidGlassAppearance.createDialogOptionBackground(view.getContext(), false));
            }
            if (label != null) {
                label.setTextColor(LiquidGlassAppearance.getTextColor(view.getContext()));
            }
            if (trailing != null) {
                trailing.setImageTintList(ColorStateList.valueOf(accentColor));
            }
            return view;
        }
    }

    public static class ItemData {
        public final int iconId, titleId;
        public final String title, description;
        public final OnClickListener onClickListener;
        public final OnInitListener onInitListener;

        public ItemData(@DrawableRes int iconId, @StringRes int titleId, OnClickListener onClickListener, OnInitListener onInitListener) {
            this.iconId = iconId;
            this.titleId = titleId;
            this.onClickListener = onClickListener;
            this.onInitListener = onInitListener;

            this.title = null;
            this.description = null;
        }

        public ItemData(@DrawableRes int iconId, String title, String description, OnClickListener onClickListener) {
            this.iconId = iconId;
            this.title = title;
            this.description = description;
            this.onClickListener = onClickListener;

            this.titleId = 0;
            this.onInitListener = null;
        }

        public interface OnClickListener {
            void onClick(Context context);
        }

        public interface OnInitListener {
            void onInit(View profileItem);
        }
    }
}
