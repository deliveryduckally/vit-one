package tk.therealsuji.vtopchennai.models;

import java.util.ArrayList;
import java.util.List;

public class GradeHistoryCourseDetails {
    public Double classStrength;
    public Double gradingStrength;
    public Double mean;            // class average
    public Double sd;              // standard deviation
    public final List<GradeRange> ranges = new ArrayList<>();   // grade wise ranges
    public boolean sGradePolicy;
    public String classNumber = "";
    public String courseType = "";
    public final List<GradeHistoryAssessment> assessments = new ArrayList<>();  // assessment wise marks
    public Double scoredTotal;

    public static class GradeRange {
        public String grade = "";
        public String range = "";

        public GradeRange(String grade, String range) {
            this.grade = grade == null ? "" : grade;
            this.range = range == null ? "" : range;
        }
    }
}
