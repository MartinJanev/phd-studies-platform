package mk.ukim.finki.phd.service.common.impl;

import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.CallStudyProgramRequiredDocument;
import mk.ukim.finki.phd.model.common.DocumentType;
import mk.ukim.finki.phd.repository.common.CallRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRequiredDocumentRepository;
import mk.ukim.finki.phd.repository.common.DocumentTypeRepository;
import mk.ukim.finki.phd.repository.common.StudyProgramRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.model.exceptions.CallNotDeletableException;
import mk.ukim.finki.phd.service.common.CallService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class CallServiceImpl implements CallService {

    /** The lifecycle, in order. V15 enforces the same chain in the database. */
    private static final List<String> LIFECYCLE =
            List.of("DRAFT", "PUBLISHED", "ACTIVE", "CLOSED", "ARCHIVED");

    /**
     * The steps back V51 permits, by override only: from → to. Nothing returns to PUBLISHED
     * or DRAFT (open question #7, reading C).
     */
    private static final Map<String, String> STEP_BACK = Map.of(
            "ARCHIVED", "CLOSED",
            "CLOSED", "ACTIVE");

    @PersistenceContext
    private EntityManager em;

    private final ApplicationRepository applications;
    private final CallRepository calls;
    private final CallStudyProgramRepository callStudyPrograms;
    private final StudyProgramRepository studyPrograms;
    private final CallStudyProgramRequiredDocumentRepository requiredDocuments;
    private final DocumentTypeRepository documentTypes;

    public CallServiceImpl(ApplicationRepository applications,
                           CallRepository calls, CallStudyProgramRepository callStudyPrograms,
                           StudyProgramRepository studyPrograms,
                           CallStudyProgramRequiredDocumentRepository requiredDocuments,
                           DocumentTypeRepository documentTypes) {
        this.applications = applications;
        this.calls = calls;
        this.callStudyPrograms = callStudyPrograms;
        this.studyPrograms = studyPrograms;
        this.requiredDocuments = requiredDocuments;
        this.documentTypes = documentTypes;
    }

    @Override
    @Transactional
    public void deleteDraft(Long callId) {
        Call call = calls.findById(callId)
                .orElseThrow(() -> new IllegalArgumentException("no конкурс " + callId));

        // V20 refuses this at the database as well; checking here is what lets the screen say
        // which of the two reasons applies instead of surfacing a constraint violation.
        if (!"DRAFT".equals(call.getStatus())) {
            throw CallNotDeletableException.alreadyPublished(call.getStatus());
        }
        // application.call_study_program_id is ON DELETE RESTRICT, so the database has always
        // refused this — but opaquely, and only after cascading through half the конкурс.
        if (applications.countByCallId(callId) > 0) {
            throw CallNotDeletableException.hasApplications();
        }
        calls.delete(call);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Call> allCalls() {
        return calls.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public Call call(Long id) {
        return calls.findById(id).orElseThrow(() -> new IllegalArgumentException("no call " + id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CallStudyProgram> programmesOf(Long callId) {
        return callStudyPrograms.findAllForDisplay().stream()
                .filter(csp -> csp.getCall().getId().equals(callId))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CallStudyProgram> openProgrammes() {
        return callStudyPrograms.findOpenForDisplay(Instant.now());
    }

    @Override
    @Transactional(readOnly = true)
    public CallStudyProgram callStudyProgram(Long callStudyProgramId) {
        return callStudyPrograms.findByIdForDisplay(callStudyProgramId)
                .orElseThrow(() -> new IllegalArgumentException("no call programme " + callStudyProgramId));
    }

    @Override
    @Transactional
    public Call createCall(String academicYear, String name, String nameEn, String organizerUnit,
                           LocalDate teachingStartsOn, Instant submissionDeadline, Instant preliminaryListDate,
                           Instant appealDeadline, Instant appealDecisionDeadline, Instant finalListDate,
                           Instant enrollmentDeadline) {
        requireAppealDecisionDeadline(appealDecisionDeadline);
        Call c = new Call();
        c.setAcademicYear(academicYear);
        c.setName(name);
        c.setNameEn(nameEn == null || nameEn.isBlank() ? name : nameEn);
        c.setOrganizerUnit(organizerUnit);
        c.setStatus("DRAFT");            // published_on stays null while DRAFT (V1 shape rule)
        c.setTeachingStartsOn(teachingStartsOn);
        c.setSubmissionDeadline(submissionDeadline);
        c.setPreliminaryListDate(preliminaryListDate);
        c.setAppealDeadline(appealDeadline);
        c.setAppealDecisionDeadline(appealDecisionDeadline);   // Art. 30, V46
        c.setFinalListDate(finalListDate);
        c.setEnrollmentDeadline(enrollmentDeadline);
        // The database checks the academic-year format, that the deadlines are in order,
        // and that only one конкурс exists per year. Violations surface as an error here.
        // критериуми за селекција are not required yet — a DRAFT may be incomplete, and
        // V15 refuses publication without them.
        return calls.saveAndFlush(c);
    }

    @Override
    @Transactional
    public void updateArt20Fields(Long callId, String organizerUnit, String selectionCriteria,
                                  String otherElements) {
        Call c = requireDraft(callId);
        c.setOrganizerUnit(organizerUnit);
        c.setSelectionCriteria(blankToNull(selectionCriteria));
        c.setOtherElements(blankToNull(otherElements));
        calls.saveAndFlush(c);
    }

    @Override
    @Transactional
    public void updateEnglishText(Long callId, String nameEn, String organizerUnitEn,
                                  String selectionCriteriaEn, String otherElementsEn) {
        Call c = requireDraft(callId);
        if (nameEn != null && !nameEn.isBlank()) {
            c.setNameEn(nameEn.strip());
        }
        c.setOrganizerUnitEn(blankToNull(organizerUnitEn));
        c.setSelectionCriteriaEn(blankToNull(selectionCriteriaEn));
        c.setOtherElementsEn(blankToNull(otherElementsEn));
        calls.saveAndFlush(c);
    }

    @Override
    @Transactional
    public void updateProgrammeTextEn(Long callStudyProgramId, String otherFeesEn, String admissionConditionsEn,
                                      String additionalConditionsEn, String gpaExceptionConditionsEn) {
        CallStudyProgram csp = callStudyProgram(callStudyProgramId);
        requireDraft(csp.getCall().getId());
        csp.setOtherFeesEn(blankToNull(otherFeesEn));
        csp.setAdmissionConditionsEn(blankToNull(admissionConditionsEn));
        csp.setAdditionalConditionsEn(blankToNull(additionalConditionsEn));
        csp.setGpaExceptionConditionsEn(blankToNull(gpaExceptionConditionsEn));
        callStudyPrograms.saveAndFlush(csp);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MissingEnglish> missingEnglish(Long callId) {
        Call c = call(callId);
        List<MissingEnglish> missing = new java.util.ArrayList<>();
        // The same pairs as V52's enforce_call_english_version, in the same order.
        if (!hasText(c.getNameEn())) missing.add(new MissingEnglish(null, "calls.name"));
        if (needsEnglish(c.getOrganizerUnit(), c.getOrganizerUnitEn())) missing.add(new MissingEnglish(null, "calls.organizerUnit"));
        if (needsEnglish(c.getSelectionCriteria(), c.getSelectionCriteriaEn())) missing.add(new MissingEnglish(null, "calls.selectionCriteria"));
        if (needsEnglish(c.getOtherElements(), c.getOtherElementsEn())) missing.add(new MissingEnglish(null, "calls.otherElements"));
        for (CallStudyProgram p : programmesOf(callId)) {
            String code = p.getStudyProgram().getCode();
            if (needsEnglish(p.getOtherFees(), p.getOtherFeesEn())) missing.add(new MissingEnglish(code, "calls.otherFees"));
            if (needsEnglish(p.getAdmissionConditions(), p.getAdmissionConditionsEn())) missing.add(new MissingEnglish(code, "calls.admissionConditions"));
            if (needsEnglish(p.getAdditionalConditions(), p.getAdditionalConditionsEn())) missing.add(new MissingEnglish(code, "calls.additionalConditions"));
            if (needsEnglish(p.getGpaExceptionConditions(), p.getGpaExceptionConditionsEn())) missing.add(new MissingEnglish(code, "calls.gpaExceptionConditions"));
        }
        return missing;
    }

    /**
     * Art. 30 puts the рок за одлучување по приговори in the конкурс, so a конкурс this
     * application creates or reschedules always states one (TX.20). Only a row written in plain
     * SQL may lack it (V46 leaves the column nullable for those).
     */
    private static void requireAppealDecisionDeadline(Instant appealDecisionDeadline) {
        if (appealDecisionDeadline == null) {
            throw new IllegalArgumentException("calls.error.appealDecisionDeadlineRequired");
        }
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    /** Filled in Macedonian and not in English; an empty Macedonian text needs no translation. */
    private static boolean needsEnglish(String mk, String en) {
        return hasText(mk) && !hasText(en);
    }

    @Override
    @Transactional
    public void updateSchedule(Long callId, LocalDate teachingStartsOn, Instant submissionDeadline,
                               Instant preliminaryListDate, Instant appealDeadline, Instant appealDecisionDeadline,
                               Instant finalListDate, Instant enrollmentDeadline) {
        requireAppealDecisionDeadline(appealDecisionDeadline);
        Call c = call(callId);
        // V33 refuses this at the database as well. Checking here is what lets the screen say
        // why, in words, instead of surfacing a trigger's exception.
        if (!"DRAFT".equals(c.getStatus())) {
            throw new IllegalStateException("calls.error.scheduleNotDraft");
        }
        c.setTeachingStartsOn(teachingStartsOn);
        c.setSubmissionDeadline(submissionDeadline);
        c.setPreliminaryListDate(preliminaryListDate);
        c.setAppealDeadline(appealDeadline);
        c.setAppealDecisionDeadline(appealDecisionDeadline);
        c.setFinalListDate(finalListDate);
        c.setEnrollmentDeadline(enrollmentDeadline);
        // The order of the five is call_deadline_order_ck's to judge (V1), as on creation.
        calls.saveAndFlush(c);
    }

    @Override
    @Transactional
    public void addProgramme(Long callId, Long studyProgramId, ProgrammeConfig config) {
        CallStudyProgram csp = new CallStudyProgram();
        csp.setCall(requireDraft(callId));
        csp.setStudyProgram(studyPrograms.findById(studyProgramId)
                .orElseThrow(() -> new IllegalArgumentException("no study programme " + studyProgramId)));
        csp.setAvailableSlots(config.availableSlots());
        csp.setTuitionAmount(config.tuitionAmount());
        csp.setTuitionCurrency("MKD");
        csp.setEctsMin(config.ectsMin());
        csp.setEctsMinIntegrated(config.ectsMinIntegrated());
        csp.setGpaMin(config.gpaMin());
        // null means this programme grants no Art. 21 exception — the absence of a rule.
        csp.setGpaMinException(config.gpaMinException());
        csp.setGpaExceptionConditions(blankToNull(config.gpaExceptionConditions()));   // Art. 21, V48
        csp.setEnglishLevelMin(config.englishLevelMin());
        // Art. 20(5). Left null when the конкурс states no duration of its own: the study
        // programme's stands, and effectiveDurationYears() resolves it at every read.
        csp.setStudyDurationYears(config.studyDurationYears());
        csp.setOtherFees(blankToNull(config.otherFees()));
        csp.setAdmissionConditions(blankToNull(config.admissionConditions()));
        csp.setAdditionalConditions(blankToNull(config.additionalConditions()));
        callStudyPrograms.saveAndFlush(csp);
    }

    @Override
    @Transactional
    public void updateProgrammeText(Long callStudyProgramId, String otherFees, String admissionConditions,
                                    String additionalConditions) {
        CallStudyProgram csp = callStudyProgram(callStudyProgramId);
        requireDraft(csp.getCall().getId());
        csp.setOtherFees(blankToNull(otherFees));
        csp.setAdmissionConditions(blankToNull(admissionConditions));
        csp.setAdditionalConditions(blankToNull(additionalConditions));
        callStudyPrograms.saveAndFlush(csp);
    }

    @Override
    @Transactional
    public void advance(Long callId, String toStatus, String actorUser) {
        Call c = call(callId);
        String expected = nextStatus(c.getStatus());
        if (expected == null || !expected.equals(toStatus)) {
            // The database says the same thing (V15). Refusing here too means the screen
            // gets a message it can translate instead of a raw constraint violation.
            throw new IllegalArgumentException(
                    "illegal конкурс transition " + c.getStatus() + " -> " + toStatus);
        }
        if ("PUBLISHED".equals(toStatus)) {
            // Art. 20(4): at least 5 months before teaching starts, checked by the DB.
            // Art. 20(3): every programme needs accredited mentors — also the DB (V15).
            // Art. 8: and the Стручен совет has confirmed each list — also the DB (V47).
            if (callStudyPrograms.countUnconfirmedMentorLists(callId) > 0) {
                throw new IllegalStateException("calls.error.mentorListUnconfirmed");
            }
            // Art. 20(1): and it is published in English too — also the DB (V50, V52).
            // The screen lists what is missing (missingEnglish).
            if (!missingEnglish(callId).isEmpty()) {
                throw new IllegalStateException("calls.error.englishMissing");
            }
            c.setPublishedOn(LocalDate.now());
        }
        // V51 records the step. Cleared explicitly so nothing set earlier in this
        // transaction is attributed to a forward step.
        setLocal("app.actor_user", actorUser == null ? "" : actorUser);
        setLocal("app.call_transition_reason", "");
        c.setStatus(toStatus);
        calls.saveAndFlush(c);
    }

    @Override
    @Transactional
    public void stepBack(Long callId, String actorUser, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("admin.calls.stepBack.error.reason");
        }
        if (actorUser == null || actorUser.isBlank()) {
            throw new IllegalArgumentException("actorUser is required — a step back records who took it");
        }
        Call c = call(callId);
        String to = previousStatus(c.getStatus());
        if (to == null) {
            // V51 refuses the same; checking here lets the screen say why.
            throw new IllegalStateException("admin.calls.stepBack.error.notReversible");
        }
        // Transaction-scoped (set_config(..., true)): the hatch closes when this call commits.
        setLocal("app.admin_override", "true");
        setLocal("app.actor_user", actorUser);
        setLocal("app.call_transition_reason", reason.strip());
        c.setStatus(to);
        calls.saveAndFlush(c);
        setLocal("app.admin_override", "");
    }

    @Override
    public String previousStatus(String currentStatus) {
        return currentStatus == null ? null : STEP_BACK.get(currentStatus);
    }

    /**
     * {@code set_config(key, value, true)} — the parameterisable form of SET LOCAL. Flush mode
     * COMMIT so the query does not push the pending status change ahead of the setting it
     * needs; see ApplicationTransitionServiceImpl for the long version.
     */
    private void setLocal(String key, String value) {
        em.createNativeQuery("SELECT set_config(?1, ?2, true)")
                .setFlushMode(FlushModeType.COMMIT)
                .setParameter(1, key)
                .setParameter(2, value)
                .getSingleResult();
    }

    @Override
    public String nextStatus(String currentStatus) {
        int at = LIFECYCLE.indexOf(currentStatus);
        return at < 0 || at == LIFECYCLE.size() - 1 ? null : LIFECYCLE.get(at + 1);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RequiredDocumentConfig> documentConfiguration(Long callStudyProgramId) {
        Map<String, Boolean> configured = new HashMap<>();
        for (CallStudyProgramRequiredDocument rd : requiredDocuments.findByCallStudyProgramId(callStudyProgramId)) {
            configured.put(rd.getDocumentTypeCode(), rd.getMandatory());
        }
        // Every type, in the V14 display order — the screen configures the whole list, so
        // the ones this конкурс does not ask for have to appear too.
        return documentTypes.findAllByOrderBySortOrderAsc().stream()
                .map(DocumentType::getCode)
                .map(code -> {
                    Boolean mandatory = configured.get(code);   // absent = not asked for
                    return new RequiredDocumentConfig(code,
                            mandatory == null ? DocumentRequirement.NOT_REQUIRED
                                    : mandatory ? DocumentRequirement.MANDATORY
                                    : DocumentRequirement.OPTIONAL);
                })
                .toList();
    }

    @Override
    @Transactional
    public void configureRequiredDocuments(Long callStudyProgramId, List<String> codes,
                                           List<String> requirements) {
        if (codes == null || requirements == null || codes.size() != requirements.size()) {
            throw new IllegalArgumentException("document codes and requirements must pair up");
        }
        CallStudyProgram csp = callStudyProgram(callStudyProgramId);
        requireDraft(csp.getCall().getId());

        // Rewrite the list rather than diffing it: it is at most eight rows, and a diff
        // would have to reason about a candidate who already uploaded a now-dropped type.
        // Dropping the requirement leaves their upload alone — application_document has no
        // FK to this table — it only stops the completeness check asking for it.
        requiredDocuments.deleteAll(requiredDocuments.findByCallStudyProgramId(callStudyProgramId));
        requiredDocuments.flush();

        for (int i = 0; i < codes.size(); i++) {
            DocumentRequirement requirement = DocumentRequirement.valueOf(requirements.get(i));
            if (requirement == DocumentRequirement.NOT_REQUIRED) {
                continue;
            }
            CallStudyProgramRequiredDocument rd = new CallStudyProgramRequiredDocument();
            rd.setCallStudyProgramId(csp.getId());
            rd.setDocumentTypeCode(codes.get(i));
            rd.setMandatory(requirement == DocumentRequirement.MANDATORY);
            requiredDocuments.save(rd);
        }
        requiredDocuments.flush();
    }

    /**
     * Configuration is a DRAFT-only act. Past DRAFT the конкурс is a published legal
     * document that candidates have applied against; amending one is the "верзионирање"
     * open question (#3), not an edit.
     */
    private Call requireDraft(Long callId) {
        Call c = call(callId);
        if (!"DRAFT".equals(c.getStatus())) {
            throw new IllegalStateException("конкурс " + callId + " is " + c.getStatus() + ", not DRAFT");
        }
        return c;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
