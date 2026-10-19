package mk.ukim.finki.phd.web.progress;

import java.time.LocalDate;

public class ConferenceForm {
    private String eventName;
    private String organizer;
    private String venue;
    private LocalDate eventStart;
    private LocalDate eventEnd;
    private String participationRole;
    private String contributionTitle;
    private String evidenceReference;

    public String getEventName() { return eventName; }
    public void setEventName(String eventName) { this.eventName = eventName; }
    public String getOrganizer() { return organizer; }
    public void setOrganizer(String organizer) { this.organizer = organizer; }
    public String getVenue() { return venue; }
    public void setVenue(String venue) { this.venue = venue; }
    public LocalDate getEventStart() { return eventStart; }
    public void setEventStart(LocalDate eventStart) { this.eventStart = eventStart; }
    public LocalDate getEventEnd() { return eventEnd; }
    public void setEventEnd(LocalDate eventEnd) { this.eventEnd = eventEnd; }
    public String getParticipationRole() { return participationRole; }
    public void setParticipationRole(String participationRole) { this.participationRole = participationRole; }
    public String getContributionTitle() { return contributionTitle; }
    public void setContributionTitle(String contributionTitle) { this.contributionTitle = contributionTitle; }
    public String getEvidenceReference() { return evidenceReference; }
    public void setEvidenceReference(String evidenceReference) { this.evidenceReference = evidenceReference; }
}
