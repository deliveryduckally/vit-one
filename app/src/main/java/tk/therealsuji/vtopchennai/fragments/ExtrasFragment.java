package tk.therealsuji.vtopchennai.fragments;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.GradeHistoryStore;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.helpers.SettingsRepository;

public class ExtrasFragment extends Fragment {

    /**
     * Grade history is no longer part of global sync — it only arrives via
     * the Fast Sync "Grade / Marks History" row. With no synced data yet,
     * prompt the user to Fast Sync first instead of opening an empty page.
     */
    private void openGradeHistoryOrPrompt() {
        if (!isAdded()) {
            return;
        }
        Context context = requireContext();

        if (GradeHistoryStore.hasData(context)) {
            SettingsRepository.openGradeHistoryFragment(requireActivity());
            return;
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.fs_grade_history)
                .setMessage(R.string.grade_history_sync_required)
                .setNegativeButton(R.string.cancel, (dialogInterface, which) -> dialogInterface.dismiss())
                .setPositiveButton(R.string.fast_sync, (dialogInterface, which) -> {
                    dialogInterface.dismiss();
                    if (isAdded()) {
                        SettingsRepository.openFastSyncFragment(requireActivity());
                    }
                })
                .create();
        dialog.show();
        LiquidGlassAppearance.applyToDialog(context, dialog);
    }

    /**
     * Academic Journey data (curriculum/basket sections plus the grade
     * history it is built on) is no longer fetched by global sync — it only
     * arrives via the Fast Sync "Academic Journey" row. With neither source
     * synced yet, prompt the user to Fast Sync first instead of opening a
     * mostly-empty page.
     */
    private void openAcademicJourneyOrPrompt() {
        if (!isAdded()) {
            return;
        }
        Context context = requireContext();

        boolean hasJourneyData = GradeHistoryStore.hasData(context);
        if (!hasJourneyData) {
            try {
                SharedPreferences preferences = SettingsRepository.getSharedPreferences(context);
                org.json.JSONObject journey = new org.json.JSONObject(
                        preferences.getString("academicJourneyData", "{}"));
                org.json.JSONArray curriculum = journey.optJSONArray("curriculum");
                org.json.JSONArray basket = journey.optJSONArray("basket");
                hasJourneyData = (curriculum != null && curriculum.length() > 0)
                        || (basket != null && basket.length() > 0);
            } catch (Exception ignored) {
            }
        }

        if (hasJourneyData) {
            SettingsRepository.openAcademicJourneyFragment(requireActivity());
            return;
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.academic_journey)
                .setMessage(R.string.journey_sync_required)
                .setNegativeButton(R.string.cancel, (dialogInterface, which) -> dialogInterface.dismiss())
                .setPositiveButton(R.string.fast_sync, (dialogInterface, which) -> {
                    dialogInterface.dismiss();
                    if (isAdded()) {
                        SettingsRepository.openFastSyncFragment(requireActivity());
                    }
                })
                .create();
        dialog.show();
        LiquidGlassAppearance.applyToDialog(context, dialog);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View extras = inflater.inflate(R.layout.fragment_extras, container, false);
        Context context = requireContext();

        RecyclerView recyclerView = extras.findViewById(R.id.recycler_view_extras);
        GridLayoutManager layoutManager = new GridLayoutManager(context, 2);
        ExtrasAdapter adapter = new ExtrasAdapter(
                SettingsRepository.getSharedPreferences(context),
                () -> SettingsRepository.openViewPagerFragment(
                        requireActivity(),
                        R.string.attendance,
                        ViewPagerFragment.TYPE_ATTENDANCE
                ),
                this::openGradeHistoryOrPrompt,
                () -> SettingsRepository.openFastSyncFragment(requireActivity()),
                this::openAcademicJourneyOrPrompt,
                () -> SettingsRepository.openCgpaPredictorFragment(requireActivity()),
                () -> SettingsRepository.openEventHubFragment(requireActivity())
        );

        recyclerView.setLayoutManager(layoutManager);
        recyclerView.setVerticalScrollBarEnabled(false);
        recyclerView.setAdapter(adapter);

        ItemTouchHelper.Callback itemTouchCallback = new ItemTouchHelper.Callback() {
            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                if (!adapter.isFeatureDraggable(viewHolder)) {
                    return 0;
                }

                int dragFlags = ItemTouchHelper.UP | ItemTouchHelper.DOWN | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT;
                return makeMovementFlags(dragFlags, 0);
            }

            @Override
            public boolean onMove(
                    @NonNull RecyclerView recyclerView,
                    @NonNull RecyclerView.ViewHolder viewHolder,
                    @NonNull RecyclerView.ViewHolder target
            ) {
                int fromPosition = viewHolder.getBindingAdapterPosition();
                int toPosition = target.getBindingAdapterPosition();
                return adapter.moveFeature(fromPosition, toPosition);
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }
        };

        ItemTouchHelper itemTouchHelper = new ItemTouchHelper(itemTouchCallback);
        itemTouchHelper.attachToRecyclerView(recyclerView);
        adapter.itemTouchHelper = itemTouchHelper;

        layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return adapter.getItemViewType(position) == ExtrasAdapter.VIEW_SECTION ? 2 : 1;
            }
        });

        int originalPaddingLeft = extras.getPaddingLeft();
        int originalPaddingTop = extras.getPaddingTop();
        int originalPaddingRight = extras.getPaddingRight();
        int originalPaddingBottom = extras.getPaddingBottom();

        getParentFragmentManager().setFragmentResultListener("customInsets", this, (requestKey, result) -> {
            int bottomNavigationHeight = result.getInt("bottomNavigationHeight");
            float density = getResources().getDisplayMetrics().density;
            extras.setPadding(
                    originalPaddingLeft + result.getInt("systemWindowInsetLeft"),
                    originalPaddingTop + result.getInt("systemWindowInsetTop"),
                    originalPaddingRight + result.getInt("systemWindowInsetRight"),
                    originalPaddingBottom + bottomNavigationHeight + (int) (20 * density)
            );
        });

        return extras;
    }

    private static final class ExtrasAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int VIEW_SECTION = 0;
        private static final int VIEW_FEATURE = 1;

        private static final String PINNED_KEY = "extrasPinnedBoxes";
        private static final String HIDDEN_KEY = "extrasHiddenBoxes";
        private static final String FAST_SYNC_ID = "fast_sync";
        private static final String ACADEMIC_JOURNEY_ID = "academic_journey";
        private static final String CGPA_PREDICTOR_ID = "cgpa_predictor";
        private static final String EVENT_HUB_ID = "event_hub";
        private static final String ATTENDANCE_ID = "attendance";
        private static final String SECTION_VISIBLE = "visible";
        private static final String SECTION_HIDDEN = "hidden";

        private static final int MENU_PIN = 1;
        private static final int MENU_HIDDEN = 2;

        private static final String GRADE_HISTORY_ID = "grade_history";

        private final SharedPreferences preferences;
        private final Runnable openAttendance;
        private final Runnable openGradeHistory;
        private final Runnable openFastSync;
        private final Runnable openAcademicJourney;
        private final Runnable openCgpaPredictor;
        private final Runnable openEventHub;
        private final List<ExtraFeature> features = new ArrayList<>();
        private final List<Row> renderedRows = new ArrayList<>();

        private ItemTouchHelper itemTouchHelper;
        private boolean renderPinnedFirst = true;
        private boolean visibleExpanded = true;
        private boolean hiddenExpanded;

        ExtrasAdapter(SharedPreferences preferences, Runnable openAttendance, Runnable openGradeHistory,
                      Runnable openFastSync, Runnable openAcademicJourney, Runnable openCgpaPredictor,
                      Runnable openEventHub) {
            this.preferences = preferences;
            this.openAttendance = openAttendance;
            this.openGradeHistory = openGradeHistory;
            this.openFastSync = openFastSync;
            this.openAcademicJourney = openAcademicJourney;
            this.openCgpaPredictor = openCgpaPredictor;
            this.openEventHub = openEventHub;

            Set<String> pinnedIds = readSet(PINNED_KEY);
            Set<String> hiddenIds = readSet(HIDDEN_KEY);
            int originalOrder = 0;

            features.add(new ExtraFeature(
                    ATTENDANCE_ID,
                    true,
                    originalOrder++,
                    pinnedIds.contains(ATTENDANCE_ID),
                    hiddenIds.contains(ATTENDANCE_ID)
            ));

            features.add(new ExtraFeature(
                    GRADE_HISTORY_ID,
                    false,
                    originalOrder++,
                    pinnedIds.contains(GRADE_HISTORY_ID),
                    hiddenIds.contains(GRADE_HISTORY_ID)
            ));

            String[] extraIds = {FAST_SYNC_ID, ACADEMIC_JOURNEY_ID, CGPA_PREDICTOR_ID, EVENT_HUB_ID};
            for (String id : extraIds) {
                features.add(new ExtraFeature(
                        id,
                        false,
                        originalOrder++,
                        pinnedIds.contains(id),
                        hiddenIds.contains(id)
                ));
            }

            render();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());

            if (viewType == VIEW_SECTION) {
                return new SectionViewHolder(inflater.inflate(R.layout.layout_extra_section_header, parent, false));
            }

            View itemView = inflater.inflate(R.layout.layout_extra_feature_box, parent, false);
            itemView.setBackground(LiquidGlassAppearance.createGlassSurface(parent.getContext()));
            itemView.setElevation(0);
            return new FeatureViewHolder(itemView);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder viewHolder, int position) {
            Row row = renderedRows.get(position);
            Context context = viewHolder.itemView.getContext();

            if (viewHolder instanceof SectionViewHolder) {
                SectionViewHolder holder = (SectionViewHolder) viewHolder;
                holder.title.setText(row.titleRes);
                holder.arrow.setText(row.expanded ? "⌄" : "›");
                holder.itemView.setContentDescription(context.getString(row.titleRes));
                holder.itemView.setOnClickListener(view -> toggleSection(row.sectionKey));
                return;
            }

            FeatureViewHolder holder = (FeatureViewHolder) viewHolder;
            ExtraFeature feature = row.feature;

            boolean gradeHistory = GRADE_HISTORY_ID.equals(feature.id);
            boolean fastSync = FAST_SYNC_ID.equals(feature.id);
            boolean journey = ACADEMIC_JOURNEY_ID.equals(feature.id);
            boolean predictor = CGPA_PREDICTOR_ID.equals(feature.id);
            boolean eventHub = EVENT_HUB_ID.equals(feature.id);
            boolean known = feature.attendance || gradeHistory || fastSync || journey || predictor || eventHub;

            holder.pinnedIcon.setVisibility(feature.pinned ? View.VISIBLE : View.GONE);
            holder.pinnedIcon.setImageTintList(ColorStateList.valueOf(LiquidGlassAppearance.getAccentColor(context)));

            int titleRes = feature.attendance ? R.string.overall_attendance
                    : gradeHistory ? R.string.grade_history
                    : fastSync ? R.string.fast_sync
                    : journey ? R.string.academic_journey
                    : predictor ? R.string.cgpa_predictor
                    : eventHub ? R.string.event_hub : 0;
            if (titleRes != 0) {
                holder.title.setText(context.getString(titleRes));
                holder.itemView.setContentDescription(context.getString(titleRes));
            } else {
                holder.title.setText("");
                holder.itemView.setContentDescription("Feature " + feature.originalOrder);
            }
            holder.checkAttendance.setVisibility(known ? View.VISIBLE : View.GONE);

            View.OnLongClickListener pressAndHoldListener = view -> {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                showFeatureOptions(view, feature);
                if (!feature.pinned && itemTouchHelper != null) {
                    itemTouchHelper.startDrag(viewHolder);
                }
                return true;
            };
            holder.itemView.setOnLongClickListener(pressAndHoldListener);

            Runnable action = feature.attendance ? openAttendance
                    : gradeHistory ? openGradeHistory
                    : fastSync ? openFastSync
                    : journey ? openAcademicJourney
                    : predictor ? openCgpaPredictor
                    : eventHub ? openEventHub : null;
            if (action != null) {
                LiquidGlassAppearance.applyAccentButton(context, holder.checkAttendance, holder.checkLabel);
                holder.checkLabel.setText(context.getString(feature.attendance ? R.string.check
                        : predictor ? R.string.open : R.string.details));
                holder.checkAttendance.setOnClickListener(view -> action.run());
                holder.checkAttendance.setOnLongClickListener(pressAndHoldListener);
            } else {
                holder.checkAttendance.setOnClickListener(null);
                holder.checkAttendance.setOnLongClickListener(null);
            }
        }

        @Override
        public int getItemCount() {
            return renderedRows.size();
        }

        @Override
        public int getItemViewType(int position) {
            return renderedRows.get(position).viewType;
        }

        private void showFeatureOptions(View anchor, ExtraFeature feature) {
            Context context = anchor.getContext();
            PopupMenu popupMenu = new PopupMenu(context, anchor);
            popupMenu.getMenu().add(0, MENU_PIN, 0, feature.pinned
                    ? context.getString(R.string.unpin)
                    : context.getString(R.string.pin));
            popupMenu.getMenu().add(0, MENU_HIDDEN, 1, feature.hidden
                    ? context.getString(R.string.visible)
                    : context.getString(R.string.hidden));
            popupMenu.setOnMenuItemClickListener(menuItem -> {
                if (menuItem.getItemId() == MENU_PIN) {
                    togglePinned(feature);
                    return true;
                }

                if (menuItem.getItemId() == MENU_HIDDEN) {
                    toggleHidden(feature);
                    return true;
                }

                return false;
            });
            popupMenu.show();
        }

        private void toggleSection(String sectionKey) {
            if (SECTION_VISIBLE.equals(sectionKey)) {
                visibleExpanded = !visibleExpanded;
            } else if (SECTION_HIDDEN.equals(sectionKey)) {
                hiddenExpanded = !hiddenExpanded;
            }
            render();
        }

        private void togglePinned(ExtraFeature feature) {
            feature.pinned = !feature.pinned;

            Set<String> pinnedIds = readSet(PINNED_KEY);
            if (feature.pinned) {
                pinnedIds.add(feature.id);
            } else {
                pinnedIds.remove(feature.id);
            }
            saveSet(PINNED_KEY, pinnedIds);
            renderPinnedFirst = true;
            render();
        }

        private void toggleHidden(ExtraFeature feature) {
            feature.hidden = !feature.hidden;

            Set<String> hiddenIds = readSet(HIDDEN_KEY);
            if (feature.hidden) {
                hiddenIds.add(feature.id);
            } else {
                hiddenIds.remove(feature.id);
            }
            saveSet(HIDDEN_KEY, hiddenIds);

            if (feature.hidden) {
                hiddenExpanded = true;
            }
            render();
        }

        private boolean isFeatureDraggable(RecyclerView.ViewHolder viewHolder) {
            if (viewHolder.getItemViewType() != VIEW_FEATURE) {
                return false;
            }

            int position = viewHolder.getBindingAdapterPosition();
            if (position == RecyclerView.NO_POSITION || position < 0 || position >= renderedRows.size()) {
                return false;
            }

            Row row = renderedRows.get(position);
            return row.viewType == VIEW_FEATURE && row.feature != null && !row.feature.pinned;
        }

        private boolean moveFeature(int fromPosition, int toPosition) {
            if (fromPosition == RecyclerView.NO_POSITION
                    || toPosition == RecyclerView.NO_POSITION
                    || fromPosition == toPosition
                    || fromPosition < 0
                    || toPosition < 0
                    || fromPosition >= renderedRows.size()
                    || toPosition >= renderedRows.size()) {
                return false;
            }

            Row fromRow = renderedRows.get(fromPosition);
            Row toRow = renderedRows.get(toPosition);
            if (fromRow.viewType != VIEW_FEATURE || toRow.viewType != VIEW_FEATURE) {
                return false;
            }

            ExtraFeature source = fromRow.feature;
            ExtraFeature target = toRow.feature;
            if (source.hidden != target.hidden || source.pinned || target.pinned) {
                return false;
            }

            int sourceOrder = source.originalOrder;
            source.originalOrder = target.originalOrder;
            target.originalOrder = sourceOrder;

            Collections.swap(renderedRows, fromPosition, toPosition);
            renderPinnedFirst = false;
            notifyItemMoved(fromPosition, toPosition);
            return true;
        }

        private void render() {
            List<ExtraFeature> visibleFeatures = new ArrayList<>();
            List<ExtraFeature> hiddenFeatures = new ArrayList<>();

            for (ExtraFeature feature : features) {
                if (feature.hidden) {
                    hiddenFeatures.add(feature);
                } else {
                    visibleFeatures.add(feature);
                }
            }

            if (renderPinnedFirst) {
                visibleFeatures.sort(Comparator
                        .comparingInt((ExtraFeature feature) -> feature.pinned ? 0 : 1)
                        .thenComparingInt(feature -> feature.originalOrder));
            } else {
                visibleFeatures.sort(Comparator.comparingInt(feature -> feature.originalOrder));
            }
            hiddenFeatures.sort(Comparator.comparingInt(feature -> feature.originalOrder));

            renderedRows.clear();
            renderedRows.add(Row.section(SECTION_VISIBLE, R.string.visible, visibleExpanded));
            if (visibleExpanded) {
                addFeatureRows(visibleFeatures);
            }

            renderedRows.add(Row.section(SECTION_HIDDEN, R.string.hidden, hiddenExpanded));
            if (hiddenExpanded) {
                addFeatureRows(hiddenFeatures);
            }

            notifyDataSetChanged();
        }

        private void addFeatureRows(List<ExtraFeature> features) {
            for (ExtraFeature feature : features) {
                renderedRows.add(Row.feature(feature));
            }
        }

        private Set<String> readSet(String key) {
            Set<String> saved = preferences.getStringSet(key, Collections.emptySet());
            return saved == null ? new HashSet<>() : new HashSet<>(saved);
        }

        private void saveSet(String key, Set<String> value) {
            preferences.edit().putStringSet(key, value).apply();
        }

        private static final class Row {
            final int viewType;
            final String sectionKey;
            final int titleRes;
            final boolean expanded;
            final ExtraFeature feature;

            private Row(int viewType, String sectionKey, int titleRes, boolean expanded, ExtraFeature feature) {
                this.viewType = viewType;
                this.sectionKey = sectionKey;
                this.titleRes = titleRes;
                this.expanded = expanded;
                this.feature = feature;
            }

            static Row section(String sectionKey, int titleRes, boolean expanded) {
                return new Row(VIEW_SECTION, sectionKey, titleRes, expanded, null);
            }

            static Row feature(ExtraFeature feature) {
                return new Row(VIEW_FEATURE, null, 0, false, feature);
            }
        }

        private static final class ExtraFeature {
            final String id;
            final boolean attendance;
            int originalOrder;
            boolean pinned;
            boolean hidden;

            ExtraFeature(String id, boolean attendance, int originalOrder, boolean pinned, boolean hidden) {
                this.id = id;
                this.attendance = attendance;
                this.originalOrder = originalOrder;
                this.pinned = pinned;
                this.hidden = hidden;
            }
        }

        private static final class SectionViewHolder extends RecyclerView.ViewHolder {
            final TextView arrow;
            final TextView title;

            SectionViewHolder(@NonNull View itemView) {
                super(itemView);
                arrow = itemView.findViewById(R.id.text_view_extra_section_arrow);
                title = itemView.findViewById(R.id.text_view_extra_section_title);
            }
        }

        private static final class FeatureViewHolder extends RecyclerView.ViewHolder {
            final TextView title;
            final View checkAttendance;
            final TextView checkLabel;
            final android.widget.ImageView pinnedIcon;

            FeatureViewHolder(@NonNull View itemView) {
                super(itemView);
                title = itemView.findViewById(R.id.text_view_extra_title);
                checkAttendance = itemView.findViewById(R.id.button_check_attendance);
                checkLabel = itemView.findViewById(R.id.text_view_check);
                pinnedIcon = itemView.findViewById(R.id.image_view_pinned);
            }
        }
    }
}
