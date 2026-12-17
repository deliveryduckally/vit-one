package tk.therealsuji.vtopchennai.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Observer;
import io.reactivex.rxjava3.disposables.Disposable;
import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.models.Mark;

/**
 * ┬─── Marks Hierarchy
 * ├─ {@link tk.therealsuji.vtopchennai.fragments.PerformanceFragment}
 * ├─ {@link MarksAdapter}          - ViewPager2 (Current File)
 * ├─ {@link MarksGroupAdapter}     - RecyclerView
 * ╰→ {@link MarksItemAdapter}      - RecyclerView
 */
public class MarksAdapter extends RecyclerView.Adapter<MarksAdapter.ViewHolder> {
    List<Observable<List<Mark.AllData>>> markObservables;
    List<String> courseNames;

    public MarksAdapter(List<Observable<List<Mark.AllData>>> markObservables, List<String> courseNames) {
        this.markObservables = markObservables;
        this.courseNames = courseNames;
    }

    @NonNull
    @Override
    public MarksAdapter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        RelativeLayout marksView = (RelativeLayout) LayoutInflater
                .from(parent.getContext())
                .inflate(R.layout.layout_marks, parent, false);

        return new ViewHolder(marksView);
    }

    @Override
    public void onBindViewHolder(@NonNull MarksAdapter.ViewHolder holder, int position) {
        this.markObservables.get(position)
                .subscribe(new Observer<List<Mark.AllData>>() {
                    @Override
                    public void onSubscribe(@io.reactivex.rxjava3.annotations.NonNull Disposable d) {
                    }

                    @Override
                    public void onNext(@io.reactivex.rxjava3.annotations.NonNull List<Mark.AllData> marks) {
                        int currentPosition = holder.getAdapterPosition();
                        if (currentPosition == RecyclerView.NO_POSITION) {
                            return;
                        }

                        String courseName = currentPosition < courseNames.size() ? courseNames.get(currentPosition) : "";
                        holder.segregateMarks(marks, courseName);
                        holder.displayMarks();
                    }

                    @Override
                    public void onError(@io.reactivex.rxjava3.annotations.NonNull Throwable e) {
                        holder.displayError("Error: " + e.getLocalizedMessage());
                    }

                    @Override
                    public void onComplete() {
                    }
                });
    }

    @Override
    public int getItemCount() {
        return this.markObservables.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        RecyclerView markGroups;
        Map<String, List<Mark.AllData>> marks;
        String courseName = "";

        public ViewHolder(@NonNull View itemView) {
            super(itemView);

            this.markGroups = itemView.findViewById(R.id.recycler_view_mark_groups);
        }

        public void segregateMarks(List<Mark.AllData> marks, String courseName) {
            this.courseName = courseName == null ? "" : courseName;
            this.marks = new HashMap<>();

            for (int i = 0; i < marks.size(); ++i) {
                Mark.AllData mark = marks.get(i);
                String courseType = mark.courseType;

                if (!this.marks.containsKey(courseType)) {
                    this.marks.put(courseType, new ArrayList<>());
                }

                Objects.requireNonNull(this.marks.get(courseType)).add(mark);
            }
        }

        public void displayMarks() {
            List<List<Mark.AllData>> markGroups = new ArrayList<>();

            markGroups.add(this.marks.get("theory"));
            markGroups.add(this.marks.get("lab"));
            markGroups.add(this.marks.get("project"));

            markGroups.removeAll(Collections.singleton(null));

            this.markGroups.setAdapter(new MarksGroupAdapter(markGroups, this.courseName));
        }

        public void displayError(String errorMessage) {
            this.markGroups.setAdapter(new EmptyStateAdapter(EmptyStateAdapter.TYPE_ERROR, errorMessage));
        }
    }
}
