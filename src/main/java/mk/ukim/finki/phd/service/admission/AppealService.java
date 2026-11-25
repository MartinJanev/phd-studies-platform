package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.admission.Appeal;
import mk.ukim.finki.phd.model.admission.AppealDocument;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.AppealAlreadyDecidedException;
import mk.ukim.finki.phd.model.exceptions.AppealWindowClosedException;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Приговор (Art. 28) — filing by the кандидат, and the ruling by the совет.
 *
 * <p>The candidate's methods are keyed by the application, because
 * {@code appeal_application_uq} allows exactly one приговор per кандидатура. The council's
 * are keyed by the приговор itself, which is what its screens address.
 */
public interface AppealService {

    /** The приговор filed on this application, if any. Ownership-checked. */
    Optional<Appeal> myAppeal(Long applicationId, String username);

    /** Прилози/докази attached to it — empty while nothing is filed. */
    List<AppealDocument> evidence(Long applicationId, String username);

    /**
     * File the приговор. Moves the application to {@code APPEAL_SUBMITTED} through the
     * guarded transition service and then records the приговор — that order is required,
     * because V8 refuses an appeal row for an application in any other status.
     *
     * <p>Which outcomes may be appealed is not decided here: V2 grants the
     * {@code → APPEAL_SUBMITTED} edge only from {@code PRELIMINARY_REJECTED} and
     * {@code INELIGIBLE}, and only to {@code CANDIDATE}, so anything else surfaces as
     * {@link mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException}.
     *
     * @param evidence прилог/доказ, optional — Art. 28(2) requires only the образложение
     * @throws AppealWindowClosedException past the конкурс's рок за приговор
     */
    Appeal file(Long applicationId, String username, String appealTypeCode,
                String rationale, MultipartFile evidence);

    /**
     * Attach further evidence while the совет has not yet ruled.
     *
     * <p>Worth having because filing is one-shot: with one приговор per application, a
     * candidate who forgets an attachment would otherwise have no way to supply it.
     */
    void attachEvidence(Long applicationId, String username, MultipartFile file);

    /** Open an attached прилог, checking it belongs to this candidate. */
    CandidateApplicationService.Download download(Long appealDocumentId, String username);

    // ---- the совет's side (Art. 28(2)-(3)) ---------------------------------

    /** Приговори nobody has ruled on yet, oldest first. */
    List<Appeal> awaitingDecision();

    /** Прилог counts keyed by приговор, so the inbox can show them without a query per row. */
    Map<Long, Long> evidenceCounts();

    /** One приговор with the кандидатура it contests. */
    Appeal forDecision(Long appealId);

    /** Прилози on one приговор — the council path, with no candidate-ownership check. */
    List<AppealDocument> evidenceFor(Long appealId);

    /** Open a прилог as the совет, without the candidate-ownership check. */
    CandidateApplicationService.Download downloadAsCouncil(Long appealDocumentId);

    /**
     * Rule on the приговор and move the кандидатура, in one transaction.
     *
     * <p>{@code decision} is {@code ACCEPTED} or {@code REJECTED} — accepting routes back to
     * {@code PRELIMINARY_ACCEPTED} (T13) and rejecting to {@code PRELIMINARY_REJECTED} (T14,
     * reason {@code APPEAL_DISMISSED}), so the Стручен совет still authors every
     * {@code FINAL_*} (Art. 29(2), decision D2).
     *
     * <p><strong>Accepting can be refused by the database</strong>, and legitimately: V3
     * requires an accredited proposed mentor with the Art. 31 initial consent, and free
     * slots on both the mentor and the programme. That arrives as
     * {@link mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException} and rolls the whole
     * ruling back — no half-decided приговор.
     *
     * @throws AppealAlreadyDecidedException the ruling is final (Art. 28(3))
     */
    void decide(Long appealId, String decision, String decisionRationale,
                ActorRole role, String actorUser);
}
