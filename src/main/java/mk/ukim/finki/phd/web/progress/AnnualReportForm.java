package mk.ukim.finki.phd.web.progress;

public class AnnualReportForm {
    private Long studentId;
    private String academicYear;
    private String researchProgress;
    private String completedWork;
    private String challenges;
    private String nextYearPlan;

    public Long getStudentId() { return studentId; }
    public void setStudentId(Long studentId) { this.studentId = studentId; }
    public String getAcademicYear() { return academicYear; }
    public void setAcademicYear(String academicYear) { this.academicYear = academicYear; }
    public String getResearchProgress() { return researchProgress; }
    public void setResearchProgress(String researchProgress) { this.researchProgress = researchProgress; }
    public String getCompletedWork() { return completedWork; }
    public void setCompletedWork(String completedWork) { this.completedWork = completedWork; }
    public String getChallenges() { return challenges; }
    public void setChallenges(String challenges) { this.challenges = challenges; }
    public String getNextYearPlan() { return nextYearPlan; }
    public void setNextYearPlan(String nextYearPlan) { this.nextYearPlan = nextYearPlan; }
}
