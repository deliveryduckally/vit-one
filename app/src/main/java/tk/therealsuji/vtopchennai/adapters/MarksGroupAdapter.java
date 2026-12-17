package tk.therealsuji.vtopchennai.adapters;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.models.Mark;

/**
 * ┬─── Marks Hierarchy
 * ├─ {@link tk.therealsuji.vtopchennai.fragments.PerformanceFragment}
 * ├─ {@link MarksAdapter}          - ViewPager2
 * ├─ {@link MarksGroupAdapter}     - RecyclerView (Current File)
 * ╰→ {@link MarksItemAdapter}      - RecyclerView
 */
public class MarksGroupAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final int VIEW_HEADER = 0;
    private static final int VIEW_GROUP = 1;

    List<List<Mark.AllData>> marks;
    String courseName;

    public MarksGroupAdapter(List<List<Mark.AllData>> marks, String courseName) {
        this.marks = marks;
        this.courseName = courseName == null ? "" : courseName;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        float pixelDensity = context.getResources().getDisplayMetrics().density;

        if (viewType == VIEW_HEADER) {
            TextView subjectName = new TextView(context);
            subjectName.setId(R.id.marks_subject_name);
            subjectName.setLayoutParams(new RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
            ));
            subjectName.setPadding(
                    (int) (20 * pixelDensity),
                    (int) (12 * pixelDensity),
                    (int) (20 * pixelDensity),
                    (int) (12 * pixelDensity)
            );
            subjectName.setBackground(null);
            subjectName.setElevation(0);
            subjectName.setGravity(Gravity.CENTER);
            subjectName.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            subjectName.setTextSize(17);
            subjectName.setTypeface(subjectName.getTypeface(), Typeface.BOLD);
            subjectName.setTextColor(LiquidGlassAppearance.getAccentColor(context));
            return new HeaderViewHolder(subjectName);
        }

        RecyclerView marksGroup = new RecyclerView(context);
        RecyclerView.LayoutParams marksGroupParams = new RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
        );
        marksGroup.setLayoutParams(marksGroupParams);
        marksGroup.setLayoutManager(new LinearLayoutManager(context));
        marksGroup.setNestedScrollingEnabled(false);

        return new ViewHolder(marksGroup);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (position == 0) {
            String displayName = courseName.trim().isEmpty()
                    ? holder.itemView.getContext().getString(R.string.na)
                    : courseName.trim();
            ((TextView) holder.itemView).setText(displayName);
            ((TextView) holder.itemView).setTextColor(LiquidGlassAppearance.getAccentColor(holder.itemView.getContext()));
            return;
        }

        ((ViewHolder) holder).setAdapter(new MarksItemAdapter(this.marks.get(position - 1)));
    }

    @Override
    public int getItemViewType(int position) {
        return position == 0 ? VIEW_HEADER : VIEW_GROUP;
    }

    @Override
    public int getItemCount() {
        return this.marks.size() + 1;
    }

    public static class HeaderViewHolder extends RecyclerView.ViewHolder {
        public HeaderViewHolder(@NonNull View itemView) {
            super(itemView);
        }
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        RecyclerView marksGroup;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            this.marksGroup = (RecyclerView) itemView;
        }

        public void setAdapter(MarksItemAdapter marksItemAdapter) {
            this.marksGroup.setAdapter(marksItemAdapter);
        }
    }
}
