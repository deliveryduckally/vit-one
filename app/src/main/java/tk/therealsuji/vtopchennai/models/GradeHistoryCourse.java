package tk.therealsuji.vtopchennai.models;

public class GradeHistoryCourse {
    public String courseId = "";
    public String courseCode = "";
    public String courseTitle = "";
    public String courseType = "";
    public double creditL;
    public double creditP;
    public double creditJ;
    public double creditC;         // total credits (C)
    public String gradingType = "";  // AG (absolute) / RG (relative) / ...
    public double grandTotal;      // marks scored
    public String grade = "";
    public boolean notCountedInGpa;  // courses not included in GPA/CGPA
    public GradeHistoryCourseDetails details;  // null if not scraped
}
