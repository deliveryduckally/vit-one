package tk.therealsuji.vtopchennai.models;

public class GradeHistorySemester {
    public String id;
    public String name;

    public GradeHistorySemester(String id, String name) {
        this.id = id == null ? "" : id;
        this.name = name == null ? "" : name;
    }
}
