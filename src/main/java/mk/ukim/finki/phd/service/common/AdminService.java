package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallCorrection;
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

    // ---- конкурси (TX.6) ---------------------------------------------------

    List<Call> allCalls();

    /**
     * Correct the text of a конкурс — its назив in both languages and the three free-text
     * Art. 20(5) elements — whatever its status. This is the fix for a typo in a конкурс that
     * has already been published, which the coordinator's own screen rightly refuses.
     *
     * <p>It is an override, so it is recorded: one {@code call_correction} row per field that
     * actually changed, keeping the superseded text and naming {@code actorUser}. A call that
     * changes nothing writes nothing.
     *
     * <p>What it deliberately cannot do: touch the рокови, the academic year or the status.
     * The рокови are frozen at publication for everyone (V33), and whether a published
     * конкурс may be amended in substance is open question #3. The database still judges the
     * result — a published конкурс cannot lose its критериуми за селекција (V15).
     */
    void correctCall(Long callId, CallText text, String actorUser);

    /** Every recorded correction, newest first. */
    List<CallCorrection> callCorrections();

    /**
     * The correctable text of a конкурс.
     *
     * @param nameEn            blank means "same as the назив", as on creation
     * @param selectionCriteria blank clears it — legal only while the конкурс is DRAFT
     * @param otherElements     blank clears it
     */
    record CallText(String name, String nameEn, String organizerUnit, String selectionCriteria,
                    String otherElements) {}

    /** Force any status, including backwards — e.g. reset to DRAFT to re-run a demo. */
    void forceStatus(Long applicationId, ApplicationStatus toStatus, String actorUser, String note);
}
