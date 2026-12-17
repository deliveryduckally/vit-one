package tk.therealsuji.vtopchennai.models;

import java.util.ArrayList;
import java.util.List;

public class GradeHistoryResult {
    public String semesterSubId = "";
    public String semesterName = "";
    public final List<GradeHistorySemester> semesters = new ArrayList<>();
    public final List<GradeHistoryCourse> courses = new ArrayList<>();
    public Double gpa;
    public String error = "";
}
