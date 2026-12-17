package tk.therealsuji.vtopchennai.adapters;

import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.models.AttendanceDetail;

public class AttendanceDetailAdapter extends RecyclerView.Adapter<AttendanceDetailAdapter.ViewHolder> {
    private final List<AttendanceDetail> attendanceDetails;

    public AttendanceDetailAdapter(List<AttendanceDetail> attendanceDetails) {
        this.attendanceDetails = attendanceDetails;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LinearLayout item = (LinearLayout) LayoutInflater
                .from(parent.getContext())
                .inflate(R.layout.layout_item_attendance_detail, parent, false);

        Context context = parent.getContext();
        float pixelDensity = context.getResources().getDisplayMetrics().density;
        item.setBackground(LiquidGlassAppearance.createGlassSurface(context));
        item.setElevation(0);
        item.setPadding(
                (int) (12 * pixelDensity),
                (int) (10 * pixelDensity),
                (int) (12 * pixelDensity),
                (int) (10 * pixelDensity)
        );

        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) item.getLayoutParams();
        params.setMargins(0, 0, 0, (int) (8 * pixelDensity));
        item.setLayoutParams(params);

        return new ViewHolder(item);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(attendanceDetails.get(position));
    }

    @Override
    public int getItemCount() {
        return attendanceDetails.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        private final TextView classDate;
        private final TextView slot;
        private final TextView status;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            classDate = itemView.findViewById(R.id.text_view_class_date);
            slot = itemView.findViewById(R.id.text_view_slot);
            status = itemView.findViewById(R.id.text_view_attendance_status);
        }

        public void bind(AttendanceDetail attendanceDetail) {
            Context context = itemView.getContext();
            int textColor = LiquidGlassAppearance.getTextColor(context);
            String na = context.getString(R.string.na);

            String classDateValue = firstNonEmpty(attendanceDetail.classDate, attendanceDetail.dayTime, na);
            String slotValue = firstNonEmpty(attendanceDetail.slot, attendanceDetail.dayTime, na);
            String statusValue = firstNonEmpty(attendanceDetail.status, na, na);

            classDate.setText(classDateValue);
            classDate.setTextColor(textColor);
            slot.setText(slotValue);
            slot.setTextColor(textColor);
            status.setText(statusValue);
            status.setTextColor(LiquidGlassAppearance.attendanceStatusColor(statusValue));
        }
    }

    private static String firstNonEmpty(String value, String fallback, String finalFallback) {
        if (value != null && !value.trim().isEmpty()) {
            return value.trim();
        }
        if (fallback != null && !fallback.trim().isEmpty()) {
            return fallback.trim();
        }
        return finalFallback;
    }
}
