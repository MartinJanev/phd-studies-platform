package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Managing конкурси (spec: "Управување со конкурс" — creating one, configuring conditions,
 * criteria, free places, required documents, deadlines, and driving the lifecycle).
 *
 * <p>WHO OWNS THIS is genuinely ambiguous in the specification: the use-case list gives
 * "Креирање конкурс / Конфигурирање услови и критериуми / Управување со рокови" to the
 * КООРДИНАТОР, while workflow Фаза 1 says the СОВЕТ defines free mentors, additional
 * conditions and selection criteria. Both roles are therefore allowed here — see
 * SecurityConfig. Worth confirming with the professor; it costs one line to narrow.
 */
public interface CallService {

    List<Call> allCalls();

    /**
     * Delete a конкурс that is still a DRAFT.
     *
     * <p>Refused once it has been published: from then on it is the public instrument the
     * whole procedure hangs from (Art. 20(1), Art. 30), and lists, приговори and решенија
     * cite it. Refused as well while any candidature exists — that one the database has
     * always enforced through {@code application.call_study_program_id} being ON DELETE
     * RESTRICT; this only turns it into something a user can read.
     *
     * <p>Deleting a draft takes its programmes with it (and their mentors, required-document
     * lists and any admission list), which is safe precisely because a draft cannot carry a
     * decision. V20 is the authority for the DRAFT rule.
     */
    void deleteDraft(Long callId);

    Call call(Long id);

    List<CallStudyProgram> programmesOf(Long callId);

    /** One programme of one конкурс, with its конкурс and programme fetched for display. */
    CallStudyProgram callStudyProgram(Long callStudyProgramId);

    /**
     * The programmes open for application right now — Art. 20(1)'s published конкурс, seen
     * from the candidate's side. A конкурс that is PUBLISHED or ACTIVE and still inside its
     * рок за пријавување.
     *
     * <p>Everything a candidate is offered must come through here. Offering a programme on
     * a draft or closed конкурс wastes the candidate's time: the submission trigger refuses
     * it at the end, after the whole application has been filled in.
     */
    List<CallStudyProgram> openProgrammes();

    /**
     * Create a конкурс in DRAFT. Deadline order and the 5-month rule are DB-enforced.
     *
     * <p>{@code appealDecisionDeadline} is the рок за одлучување по приговори Art. 30 puts in the
     * конкурс (TX.20): required, after the appeal deadline and no later than the конечна листа
     * ({@code call_appeal_decision_deadline_ck}, V46).
     */
    Call createCall(String academicYear, String name, String nameEn, String organizerUnit,
                    LocalDate teachingStartsOn, Instant submissionDeadline, Instant preliminaryListDate,
                    Instant appealDeadline, Instant appealDecisionDeadline, Instant finalListDate,
                    Instant enrollmentDeadline);

    /**
     * The конкурс-level Art. 20(5) free-text elements: организатор/единица, критериуми за
     * селекција, други елементи.
     *
     * <p>DRAFT only. Changing the criteria a конкурс was published under would change the
     * rules candidates applied against, and whether an amendment is instead a new *version*
     * of the конкурс depends on what "верзионирање на конкурсот" means — open question #3.
     * So this refuses past DRAFT rather than encoding a guess. Deliberately not a database
     * rule for the same reason: the answer may require a temporal table, not a CHECK.
     */
    void updateArt20Fields(Long callId, String organizerUnit, String selectionCriteria,
                           String otherElements);

    /**
     * The English version of the конкурс-level texts (Art. 20(1), TX.19): the назив, the
     * организатор/единица, the критериуми за селекција and the други елементи. DRAFT only, as
     * {@link #updateArt20Fields}; after publication an administrator corrects them
     * ({@code AdminService.correctCall}). A blank value clears the text; a blank назив keeps
     * the current one, since {@code name_en} is NOT NULL.
     */
    void updateEnglishText(Long callId, String nameEn, String organizerUnitEn, String selectionCriteriaEn,
                           String otherElementsEn);

    /**
     * The English version of one programme's texts (Art. 20(1)), the 7.50 exception's
     * conditions (V48) among them; DRAFT only, as {@link #updateProgrammeText}.
     */
    void updateProgrammeTextEn(Long callStudyProgramId, String otherFeesEn, String admissionConditionsEn,
                               String additionalConditionsEn, String gpaExceptionConditionsEn);

    /**
     * What still has no English version. Empty when the конкурс may be published as far as
     * Art. 20(1) is concerned. V50/V52 enforce the same rule.
     */
    List<MissingEnglish> missingEnglish(Long callId);

    /**
     * One text with no English version.
     *
     * @param programmeCode the study programme's code for a programme text, null for the конкурс's own
     * @param fieldKey      the message key of the field's label, e.g. {@code calls.selectionCriteria}
     */
    record MissingEnglish(String programmeCode, String fieldKey) {}

    /**
     * Change when teaching starts and the five рокови of Art. 30, while the конкурс is DRAFT.
     *
     * <p>DRAFT only, and unlike {@link #updateArt20Fields} that is a database rule as well
     * (V33): from publication the рокови are part of the public act — Art. 20(5) requires
     * them to be in it, candidates order their affairs by them, and V16/V17 hold candidates
     * to two of them. A refusal for that reason is thrown as
     * {@code calls.error.scheduleNotDraft}, a key the screen can show as it is.
     *
     * <p>The order of the five ({@code call_deadline_order_ck}) and Art. 20(4)'s five months
     * ({@code call_published_5_months_ck}) are still the database's to judge, as on creation.
     */
    void updateSchedule(Long callId, LocalDate teachingStartsOn, Instant submissionDeadline,
                        Instant preliminaryListDate, Instant appealDeadline, Instant appealDecisionDeadline,
                        Instant finalListDate, Instant enrollmentDeadline);

    /** Add a study programme to a конкурс (Art. 20(5), Art. 23(2)). */
    void addProgramme(Long callId, Long studyProgramId, ProgrammeConfig config);

    /**
     * The per-programme Art. 20(5) prose: другите давачки, условите за запишување, and the
     * U5 дополнителни услови. DRAFT only, for the same reason as
     * {@link #updateArt20Fields}.
     */
    void updateProgrammeText(Long callStudyProgramId, String otherFees, String admissionConditions,
                             String additionalConditions);

    /** {@link #updateEnglishText} without touching the English назив. */
    default void updateEnglishVersion(Long callId, String organizerUnitEn, String selectionCriteriaEn,
                                      String otherElementsEn) {
        updateEnglishText(callId, null, organizerUnitEn, selectionCriteriaEn, otherElementsEn);
    }

    /**
     * Move the конкурс one step along {@code DRAFT → PUBLISHED → ACTIVE → CLOSED → ARCHIVED}.
     * The step's legality is a database rule (V15), as is Art. 20(4)'s five months and
     * Art. 20(3)'s "листа на ментори утврдена пред објавување" — this method sets
     * {@code publishedOn} on the way into PUBLISHED and lets the database judge the rest.
     *
     * <p>{@code actorUser} is recorded on the step in {@code call_status_change} (V51).
     *
     * <p>Publication also needs the English version (Art. 20(1), V50/V52): refused here first, as
     * {@code calls.error.englishMissing}, so the screen can say so in words.
     */
    void advance(Long callId, String toStatus, String actorUser);

    /** The status this конкурс may move to next, or null when it is ARCHIVED. */
    String nextStatus(String currentStatus);

    /**
     * Take one lifecycle step back (TX.11): {@code ARCHIVED → CLOSED} or
     * {@code CLOSED → ACTIVE}, and nothing else — a конкурс never returns to
     * {@code PUBLISHED} or {@code DRAFT}. Reading C of open question #7, an assumption.
     *
     * <p>An override: it opens V7's {@code app.admin_override} hatch for this one statement,
     * names {@code actorUser} and requires a reason, all of which V51 records. Only
     * {@code AdminService} calls it, and {@code /admin/**} is {@code SYSTEM_ADMIN}-only.
     *
     * @throws IllegalArgumentException {@code admin.calls.stepBack.error.reason} without a reason
     * @throws IllegalStateException    {@code admin.calls.stepBack.error.notReversible} from any
     *                                  other status
     */
    void stepBack(Long callId, String actorUser, String reason);

    /** The status a step back from {@code currentStatus} leads to, or null when there is none. */
    String previousStatus(String currentStatus);

    /**
     * Every document type with how this конкурс/programme currently treats it (Art. 25).
     * Types the конкурс does not ask for are included, as {@code NOT_REQUIRED}, because the
     * screen configures the whole list at once.
     */
    List<RequiredDocumentConfig> documentConfiguration(Long callStudyProgramId);

    /**
     * Replace the required-document list for one конкурс/programme. The two lists are
     * parallel — {@code codes[i]} is configured as {@code requirements[i]} — which is how
     * the form posts one row per document type.
     *
     * <p>Creating new document types is deliberately not possible: the coordinator picks
     * from the eight fixed rows in {@code document_type}, and {@code OTHER} is the escape
     * hatch for "други документи утврдени во конкурсот".
     */
    void configureRequiredDocuments(Long callStudyProgramId, List<String> codes,
                                    List<String> requirements);

    /**
     * One programme's configuration within a конкурс. A record rather than a dozen
     * positional parameters, because half of them are {@code BigDecimal} and a transposed
     * pair of thresholds would be a silent legal error, not a compile failure.
     *
     * @param studyDurationYears   Art. 20(5) времетраење; null restates the programme's own
     * @param gpaMinException      Art. 21's 7.50 floor; null means this programme grants none
     * @param otherFees            Art. 20(5) "и другите давачки", beyond tuition
     * @param admissionConditions  Art. 20(5) условите за запишување, as prose. Never parsed —
     *                             U1–U3 are evaluated from the threshold fields
     * @param additionalConditions Art. 23(2) / U5 дополнителни услови for this programme
     */
    record ProgrammeConfig(int availableSlots, BigDecimal tuitionAmount, BigDecimal ectsMin,
                           BigDecimal ectsMinIntegrated, BigDecimal gpaMin, BigDecimal gpaMinException,
                           String englishLevelMin, Short studyDurationYears, String otherFees,
                           String admissionConditions, String additionalConditions,
                           String gpaExceptionConditions) {}

    /** How a конкурс/programme treats one document type. */
    enum DocumentRequirement {
        /** Not asked for at all — no row in {@code call_study_program_required_document}. */
        NOT_REQUIRED,
        /** Asked for, but the candidate may submit without it ({@code mandatory = false}). */
        OPTIONAL,
        /** The database refuses submission without it ({@code mandatory = true}). */
        MANDATORY
    }

    record RequiredDocumentConfig(String documentTypeCode, DocumentRequirement requirement) {}
}
