package tk.therealsuji.vtopchennai.adapters;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Calendar;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.SingleObserver;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.AppDatabase;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.interfaces.TimetableDao;
import tk.therealsuji.vtopchennai.models.Timetable;

/**
 * ┬─── Timetable Hierarchy
 * ├─ {@link tk.therealsuji.vtopchennai.fragments.HomeFragment}
 * ├─ {@link TimetableAdapter}      - ViewPager2 (Current File)
 * ╰→ {@link TimetableItemAdapter}  - RecyclerView
 */
public class TimetableAdapter extends RecyclerView.Adapter<TimetableAdapter.ViewHolder> {
    Context applicationContext;
    private final Calendar weekSunday;

    public TimetableAdapter() {
        this.weekSunday = sundayOf(Calendar.getInstance());
    }

    public TimetableAdapter(Calendar weekSunday) {
        this.weekSunday = sundayOf(weekSunday == null ? Calendar.getInstance() : weekSunday);
    }

    private static Calendar sundayOf(Calendar date) {
        Calendar sunday = (Calendar) date.clone();
        sunday.set(Calendar.HOUR_OF_DAY, 0);
        sunday.set(Calendar.MINUTE, 0);
        sunday.set(Calendar.SECOND, 0);
        sunday.set(Calendar.MILLISECOND, 0);
        sunday.add(Calendar.DAY_OF_YEAR, -(sunday.get(Calendar.DAY_OF_WEEK) - 1));
        return sunday;
    }

    @NonNull
    @Override
    public TimetableAdapter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        this.applicationContext = context.getApplicationContext();

        FrameLayout page = new FrameLayout(context);
        page.setLayoutParams(new ViewGroup.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
        ));

        RecyclerView timetableView = new RecyclerView(context);
        FrameLayout.LayoutParams timetableParams = new FrameLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
        );
        timetableView.setLayoutManager(new LinearLayoutManager(context));
        page.addView(timetableView, timetableParams);

        TextView emptyState = new TextView(context);
        emptyState.setGravity(Gravity.CENTER);
        emptyState.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        emptyState.setTextSize(20);
        emptyState.setTextColor(LiquidGlassAppearance.getTextColor(context));
        emptyState.setVisibility(View.GONE);

        FrameLayout.LayoutParams emptyStateParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
        );
        int sideMargin = (int) (20 * context.getResources().getDisplayMetrics().density);
        emptyStateParams.setMargins(sideMargin, 0, sideMargin, 0);
        page.addView(emptyState, emptyStateParams);

        // Banner shown when the date follows a different day order
        // (e.g. "Thursday day order" on a Saturday); the timetable below
        // it then holds that weekday's slots. The RecyclerView gets top
        // padding while the banner is visible so nothing is covered.
        TextView dayOrderBanner = new TextView(context);
        dayOrderBanner.setGravity(Gravity.CENTER);
        dayOrderBanner.setSingleLine(true);
        dayOrderBanner.setTextSize(14);
        dayOrderBanner.setTypeface(dayOrderBanner.getTypeface(), android.graphics.Typeface.BOLD);
        dayOrderBanner.setTextColor(LiquidGlassAppearance.getAccentColor(context));
        dayOrderBanner.setBackground(LiquidGlassAppearance.createGlassSurface(context));
        dayOrderBanner.setVisibility(View.GONE);
        int bannerPadding = (int) (10 * context.getResources().getDisplayMetrics().density);
        dayOrderBanner.setPadding(bannerPadding, bannerPadding, bannerPadding, bannerPadding);

        FrameLayout.LayoutParams bannerParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
        );
        int bannerMargin = (int) (16 * context.getResources().getDisplayMetrics().density);
        bannerParams.setMargins(bannerMargin, bannerMargin, bannerMargin, 0);
        page.addView(dayOrderBanner, bannerParams);

        return new ViewHolder(page, timetableView, emptyState, dayOrderBanner);
    }

    @Override
    public void onBindViewHolder(@NonNull TimetableAdapter.ViewHolder holder, int position) {
        AppDatabase appDatabase = AppDatabase.getInstance(this.applicationContext);
        TimetableDao timetableDao = appDatabase.timetableDao();
        int day = position;
        holder.showTimetable();

        // Pages are concrete dates of the displayed week. When Academic
        // Calendar data exists for a date: day-order swaps show the
        // effective weekday's classes, holidays/exam days show the calendar
        // note. When the month isn't scraped, fall back to the regular
        // weekday slots exactly as before.
        Calendar date = (Calendar) this.weekSunday.clone();
        date.add(Calendar.DAY_OF_YEAR, day);
        int actualWeekday = date.get(Calendar.DAY_OF_WEEK) - 1;
        int queryDay = actualWeekday;
        try {
            Context ctx = holder.itemView.getContext();
            org.json.JSONObject entry = tk.therealsuji.vtopchennai.helpers.AcademicCalendarStore
                    .entryForDate(ctx, date.get(Calendar.YEAR), date.get(Calendar.MONTH) + 1, date.get(Calendar.DAY_OF_MONTH));
            boolean monthScraped = tk.therealsuji.vtopchennai.helpers.AcademicCalendarStore.hasMonth(
                    ctx, date.get(Calendar.YEAR), date.get(Calendar.MONTH) + 1);
            if (entry == null && monthScraped) {
                holder.showEmptyState(ctx.getString(R.string.calendar_no_classes));
                return;
            }
            // A blank cell carries no calendar information: treat it like an
            // unscraped date and fall through to the regular weekday slots.
            if (entry != null && tk.therealsuji.vtopchennai.helpers.AcademicCalendarStore.hasText(entry)) {
                int effective = tk.therealsuji.vtopchennai.helpers.AcademicCalendarStore
                        .effectiveWeekday(entry, actualWeekday);
                if (effective < 0) {
                    holder.showEmptyState(tk.therealsuji.vtopchennai.helpers.AcademicCalendarStore
                            .displayText(entry));
                    return;
                }
                queryDay = effective;
                String orderLabel = tk.therealsuji.vtopchennai.helpers.AcademicCalendarStore
                        .dayOrderLabel(entry, actualWeekday);
                if (!orderLabel.isEmpty()) {
                    holder.showDayOrderBanner(orderLabel);
                }
            }
        } catch (Exception ignored) {
        }
        final int effectiveDay = queryDay;
        final Calendar pageDate = (Calendar) date.clone();

        timetableDao
                .get(effectiveDay)
                .subscribeOn(Schedulers.single())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(new SingleObserver<List<Timetable.AllData>>() {
                    @Override
                    public void onSubscribe(@io.reactivex.rxjava3.annotations.NonNull Disposable d) {

                    }

                    @Override
                    public void onSuccess(@io.reactivex.rxjava3.annotations.NonNull List<Timetable.AllData> timetable) {
                        if (timetable.size() == 0) {
                            holder.showEmptyState(holder.itemView.getContext().getString(R.string.no_classes));
                            return;
                        }

                        Calendar today = Calendar.getInstance();
                        today.set(Calendar.HOUR_OF_DAY, 0);
                        today.set(Calendar.MINUTE, 0);
                        today.set(Calendar.SECOND, 0);
                        today.set(Calendar.MILLISECOND, 0);
                        int status = TimetableItemAdapter.STATUS_FUTURE;

                        if (pageDate.equals(today)) {
                            status = TimetableItemAdapter.STATUS_PRESENT;
                        } else if (pageDate.before(today)) {
                            status = TimetableItemAdapter.STATUS_PAST;
                        }

                        holder.timetableView.setAdapter(new TimetableItemAdapter(timetable, status));
                    }

                    @Override
                    public void onError(@io.reactivex.rxjava3.annotations.NonNull Throwable e) {
                        holder.showEmptyState("Error: " + e.getLocalizedMessage());
                    }
                });
    }

    @Override
    public int getItemCount() {
        return 7;
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        private final RecyclerView timetableView;
        private final TextView emptyState;
        private final TextView dayOrderBanner;

        public ViewHolder(@NonNull View itemView, RecyclerView timetableView, TextView emptyState,
                          TextView dayOrderBanner) {
            super(itemView);
            this.timetableView = timetableView;
            this.emptyState = emptyState;
            this.dayOrderBanner = dayOrderBanner;
            itemView.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                    centerEmptyState()
            );
        }

        public void showDayOrderBanner(String label) {
            this.dayOrderBanner.setText(label);
            this.dayOrderBanner.setVisibility(View.VISIBLE);
            // Reserve space at the top of the list for the banner.
            this.dayOrderBanner.post(() -> {
                float density = this.dayOrderBanner.getResources().getDisplayMetrics().density;
                int bannerHeight = this.dayOrderBanner.getHeight();
                if (bannerHeight == 0) {
                    int width = itemView.getWidth() > 0 ? itemView.getWidth()
                            : this.dayOrderBanner.getResources().getDisplayMetrics().widthPixels;
                    this.dayOrderBanner.measure(
                            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    bannerHeight = this.dayOrderBanner.getMeasuredHeight();
                }
                int top = bannerHeight + (int) (24 * density);
                this.timetableView.setPadding(
                        this.timetableView.getPaddingLeft(), top,
                        this.timetableView.getPaddingRight(), this.timetableView.getPaddingBottom());
                this.timetableView.setClipToPadding(false);
            });
        }

        private void hideDayOrderBanner() {
            this.dayOrderBanner.setVisibility(View.GONE);
            this.timetableView.setPadding(0, 0, 0, 0);
        }

        public void showEmptyState(String message) {
            hideDayOrderBanner();
            this.timetableView.setVisibility(View.GONE);
            this.emptyState.setText(message);
            this.emptyState.setTranslationY(0);
            this.emptyState.setVisibility(View.VISIBLE);
            centerEmptyState();
        }

        public void showTimetable() {
            hideDayOrderBanner();
            this.emptyState.setVisibility(View.GONE);
            this.emptyState.setTranslationY(0);
            this.timetableView.setAdapter(null);
            this.timetableView.setVisibility(View.VISIBLE);
        }

        private void centerEmptyState() {
            itemView.post(() -> {
                if (this.emptyState.getVisibility() != View.VISIBLE || itemView.getHeight() == 0) {
                    return;
                }

                int[] pagePosition = new int[2];
                itemView.getLocationOnScreen(pagePosition);
                int visibleBottom = pagePosition[1] + itemView.getHeight();

                View navigation = itemView.getRootView().findViewById(R.id.bottom_navigation_host);
                if (navigation != null && navigation.getVisibility() == View.VISIBLE) {
                    int[] navigationPosition = new int[2];
                    navigation.getLocationOnScreen(navigationPosition);
                    visibleBottom = Math.min(visibleBottom, navigationPosition[1]);
                }

                int targetCenter = pagePosition[1] + (visibleBottom - pagePosition[1]) / 2;
                int[] messagePosition = new int[2];
                this.emptyState.getLocationOnScreen(messagePosition);
                float currentCenter = messagePosition[1] + this.emptyState.getHeight() / 2f
                        - this.emptyState.getTranslationY();
                this.emptyState.setTranslationY(targetCenter - currentCenter);
            });
        }
    }
}
