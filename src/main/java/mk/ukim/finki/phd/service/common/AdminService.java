package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;

import java.util.List;

/**
 * Administration and demo tooling: see every application, correct one, delete one, or
 * force it to any status.
 *
 * <p>Forcing a status still goes through the guarded transition service as
 * {@code SYSTEM_ADMIN}, so it is recorded in the audit trail like any other change —
 * an override is always visible as an override, never invisible.
 */
public interface AdminService {

    List<Application> allApplications();

    /** Correct the free-text fields of an application. Does not touch status. */
    void editApplication(Long applicationId, String researchInterest);

    /** Delete an application and everything hanging off it. */
    void deleteApplication(Long applicationId);

    /** Force any status, including backwards — e.g. reset to DRAFT to re-run a demo. */
    void forceStatus(Long applicationId, ApplicationStatus toStatus, String actorUser, String note);
}
