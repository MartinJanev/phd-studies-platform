package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.service.admission.MentorService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Slice 0 — the coordinator's setup, against real PostgreSQL.
 *
 * <p>Covers the Art. 20(5) elements added in V15, the required-document configuration
 * (Art. 25), and the конкурс lifecycle including its refusals: publication without
 * programmes, without accredited mentors (Art. 20(3)), without selection criteria, less
 * than five months before teaching starts (Art. 20(4)), and every step off the chain.
 *
 * <p>Deliberately NOT {@code @Transactional}, for the reason given in
 * {@link ApplicationTransitionServiceTest}: a trigger rejection aborts the Postgres
 * transaction, so one shared test transaction would poison later assertions.
 */
@SpringBootTest
@Testcontainers
class CallConfigurationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    private static final long INF = 1L;
    private static final long KNI = 2L;
    private static final long MENTOR = 1L;

    @Autowired CallService calls;
    @Autowired MentorService mentors;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE call_study_program_mentor, call_study_program_required_document,
                     application, call_study_program, candidate, call, mentor, professor, study_program
            RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
              (1,'INF','Информатика','Informatics',3,180),
              (2,'KNI','Компјутерски науки','Computer Science',4,240);

            -- The person and the accreditation are separate rows since V22.
            INSERT INTO professor (id, first_name, last_name, email, title)
            VALUES (1,'Билјана','Тојтовска','biljana@finki.ukim.mk','проф. д-р');
            INSERT INTO mentor (id, professor_id) VALUES (1,1);
            """);
    }

    /** A bare DRAFT — no programmes, no criteria. What "Креирај конкурс" actually produces. */
    private Long draftCall() {
        return draftCall("2030/2031", LocalDate.now().plusMonths(8));
    }

    private Long draftCall(String academicYear, LocalDate teachingStarts) {
        return calls.createCall(academicYear, "Конкурс " + academicYear, "Call " + academicYear,
                "ФИНКИ, УКИМ", teachingStarts,
                Instant.now().plusSeconds(86_400),
                Instant.now().plusSeconds(2 * 86_400),
                Instant.now().plusSeconds(3 * 86_400),
                Instant.now().plusSeconds(3 * 86_400 + 43_200),   // рок за одлучување по приговори
                Instant.now().plusSeconds(4 * 86_400),
                Instant.now().plusSeconds(5 * 86_400)).getId();
    }

    /** A DRAFT that satisfies every publication rule: criteria, a programme, a mentor. */
    private Long publishableCall() {
        Long id = draftCall();
        calls.updateArt20Fields(id, "ФИНКИ, УКИМ", "Просек 60%, истражувачки интерес 40%.", null);
        mentors.accredit(addProgramme(id, INF, null), MENTOR, 3);
        readyToPublish(id);
        return id;
    }

    private Long addProgramme(Long callId, long studyProgramId, Short duration) {
        calls.addProgramme(callId, studyProgramId, new CallService.ProgrammeConfig(
                10, new BigDecimal("60000"), new BigDecimal("300"), new BigDecimal("360"),
                new BigDecimal("8.00"), null, "B2", duration, null, null, null, null));
        return jdbc.queryForObject("""
                SELECT id FROM call_study_program WHERE call_id = ? AND study_program_id = ?
                """, Long.class, callId, studyProgramId);
    }

    /**
     * Art. 20(1), V50/V52: a конкурс is published with an English version of every text it has.
     * Filled in for the конкурс and each of its programmes, so the tests about other
     * publication rules test those rules and not this one. Empty Macedonian texts may still
     * carry English; that is allowed.
     */
    private void translate(Long callId) {
        calls.updateEnglishText(callId, "Call", "FCSE, UKIM", "Criteria in English.", "Other elements.");
        for (var p : calls.programmesOf(callId)) {
            calls.updateProgrammeTextEn(p.getId(), "Other fees.", "Admission conditions.", "Additional conditions.",
                    "Conditions for the GPA exception.");
        }
    }

    /** The coordinator's publish step, with the English version in place. */
    private void publish(Long callId) {
        readyToPublish(callId);
        calls.advance(callId, "PUBLISHED", "koordinator");
    }

    private String status(Long callId) {
        return jdbc.queryForObject("SELECT status FROM call WHERE id = ?", String.class, callId);
    }

    // -----------------------------------------------------------------
    // T0.4 — the Art. 20(5) elements
    // -----------------------------------------------------------------

    @Test
    void aCallIsBornAsADraftAndCarriesItsOrganizer() {
        Long id = draftCall();
        assertThat(status(id)).isEqualTo("DRAFT");
        assertThat(calls.call(id).getOrganizerUnit()).isEqualTo("ФИНКИ, УКИМ");
        // A DRAFT may be incomplete: the criteria are only required at publication.
        assertThat(calls.call(id).getSelectionCriteria()).isNull();
    }

    @Test
    void art20FieldsAreStored() {
        Long id = draftCall();
        calls.updateArt20Fields(id, "ФИНКИ, УКИМ", "Просек 60%, истражувачки интерес 40%.",
                "Пријавите се поднесуваат електронски.");

        var call = calls.call(id);
        assertThat(call.getSelectionCriteria()).contains("Просек 60%");
        assertThat(call.getOtherElements()).contains("електронски");
    }

    @Test
    void art20FieldsCannotBeChangedOncePublished() {
        Long id = publishableCall();
        publish(id);

        // Changing the criteria candidates applied against is not an edit — see open
        // question #3 on what "верзионирање на конкурсот" means.
        assertThatThrownBy(() -> calls.updateArt20Fields(id, "ФИНКИ", "нови критериуми", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not DRAFT");
    }

    @Test
    void durationIsTheProgrammesUnlessTheCallRestatesIt() {
        Long id = draftCall();

        Long inherited = addProgramme(id, INF, null);
        assertThat(calls.callStudyProgram(inherited).getStudyDurationYears()).isNull();
        assertThat(calls.callStudyProgram(inherited).effectiveDurationYears()).isEqualTo((short) 3);

        Long restated = addProgramme(id, KNI, (short) 5);
        assertThat(calls.callStudyProgram(restated).effectiveDurationYears()).isEqualTo((short) 5);
    }

    @Test
    void theDatabaseRefusesADurationBelowThreeYears() {
        Long csp = addProgramme(draftCall(), INF, null);
        // Art. 33(1): најмалку три години.
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE call_study_program SET study_duration_years = 2 WHERE id = ?", csp))
                .isInstanceOf(Exception.class);
    }

    @Test
    void perProgrammeProseIsStored() {
        Long csp = addProgramme(draftCall(), INF, null);
        calls.updateProgrammeText(csp, "Партиципација 3.000 ден.",
                "300 ЕКТС збирно и просек 8.00.", "Интервју пред советот.");

        var programme = calls.callStudyProgram(csp);
        assertThat(programme.getOtherFees()).contains("3.000");
        assertThat(programme.getAdmissionConditions()).contains("300 ЕКТС");
        assertThat(programme.getAdditionalConditions()).contains("Интервју");
    }

    // -----------------------------------------------------------------
    // T0.1 — the required-document list (Art. 25)
    // -----------------------------------------------------------------

    @Test
    void everyDocumentTypeIsOfferedAndNoneIsRequiredByDefault() {
        Long csp = addProgramme(draftCall(), INF, null);
        var config = calls.documentConfiguration(csp);

        assertThat(config).hasSize(8);
        assertThat(config).allMatch(c -> c.requirement() == CallService.DocumentRequirement.NOT_REQUIRED);
        // V14's display order, not whatever the database happens to return.
        assertThat(config.get(0).documentTypeCode()).isEqualTo("APPLICATION_FORM");
        assertThat(config.get(7).documentTypeCode()).isEqualTo("OTHER");
    }

    @Test
    void configuringWritesOnlyTheTypesTheCallAsksFor() {
        Long csp = addProgramme(draftCall(), INF, null);
        calls.configureRequiredDocuments(csp,
                List.of("APPLICATION_FORM", "CV", "DIPLOMA"),
                List.of("MANDATORY", "OPTIONAL", "NOT_REQUIRED"));

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM call_study_program_required_document WHERE call_study_program_id = ?
                """, Integer.class, csp)).isEqualTo(2);

        assertThat(calls.documentConfiguration(csp)).contains(
                new CallService.RequiredDocumentConfig("APPLICATION_FORM", CallService.DocumentRequirement.MANDATORY),
                new CallService.RequiredDocumentConfig("CV", CallService.DocumentRequirement.OPTIONAL),
                new CallService.RequiredDocumentConfig("DIPLOMA", CallService.DocumentRequirement.NOT_REQUIRED));
    }

    @Test
    void reconfiguringReplacesTheWholeList() {
        Long csp = addProgramme(draftCall(), INF, null);
        calls.configureRequiredDocuments(csp, List.of("CV"), List.of("MANDATORY"));
        calls.configureRequiredDocuments(csp, List.of("DIPLOMA"), List.of("MANDATORY"));

        assertThat(jdbc.queryForList("""
                SELECT document_type_code FROM call_study_program_required_document
                 WHERE call_study_program_id = ?
                """, String.class, csp)).containsExactly("DIPLOMA");
    }

    @Test
    void documentsCannotBeReconfiguredOncePublished() {
        Long id = publishableCall();
        Long csp = jdbc.queryForObject(
                "SELECT id FROM call_study_program WHERE call_id = ?", Long.class, id);
        publish(id);

        assertThatThrownBy(() -> calls.configureRequiredDocuments(csp, List.of("CV"), List.of("MANDATORY")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void mismatchedFormRowsAreRejected() {
        Long csp = addProgramme(draftCall(), INF, null);
        assertThatThrownBy(() -> calls.configureRequiredDocuments(
                csp, List.of("CV", "DIPLOMA"), List.of("MANDATORY")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // -----------------------------------------------------------------
    // T0.2 / T0.5 — the lifecycle and its refusals
    // -----------------------------------------------------------------

    @Test
    void theWholeLifecycleRunsDraftToArchived() {
        Long id = publishableCall();

        publish(id);
        assertThat(status(id)).isEqualTo("PUBLISHED");
        assertThat(calls.call(id).getPublishedOn()).isEqualTo(LocalDate.now());

        calls.advance(id, "ACTIVE", "koordinator");
        calls.advance(id, "CLOSED", "koordinator");
        calls.advance(id, "ARCHIVED", "koordinator");
        assertThat(status(id)).isEqualTo("ARCHIVED");
        assertThat(calls.nextStatus("ARCHIVED")).isNull();
    }

    @Test
    void publicationIsRefusedWithoutStudyProgrammes() {
        Long id = draftCall();
        calls.updateArt20Fields(id, "ФИНКИ, УКИМ", "Критериуми.", null);
        english(id);

        // Art. 20(5): a конкурс with no programmes advertises no places.
        assertThatThrownBy(() -> publish(id))
                .hasMessageContaining("без студиски програми");
        assertThat(status(id)).isEqualTo("DRAFT");
    }

    /** T0.5 — "листа на ментори утврдена ПРЕД објавување на конкурсот" (Art. 20(3)). */
    @Test
    void publicationIsRefusedWhileAProgrammeHasNoAccreditedMentor() {
        Long id = draftCall();
        calls.updateArt20Fields(id, "ФИНКИ, УКИМ", "Критериуми.", null);
        addProgramme(id, INF, null);
        english(id);

        assertThatThrownBy(() -> publish(id))
                .hasMessageContaining("без акредитирани ментори");
        assertThat(status(id)).isEqualTo("DRAFT");
    }

    @Test
    void publicationIsRefusedWhenOnlySomeProgrammesHaveMentors() {
        Long id = publishableCall();   // INF has a mentor
        addProgramme(id, KNI, null);   // KNI does not

        assertThatThrownBy(() -> publish(id))
                .hasMessageContaining("без акредитирани ментори");
    }

    /** Art. 20(5): критериумите за селекција must be stated in the Конкурс. */
    @Test
    void publicationIsRefusedWithoutSelectionCriteria() {
        Long id = draftCall();
        mentors.accredit(addProgramme(id, INF, null), MENTOR, 3);
        readyToPublish(id);
        // Everything else is in place; only the criteria are missing.
        assertThatThrownBy(() -> publish(id))
                .hasMessageContaining("call_selection_criteria_required_ck");
        assertThat(status(id)).isEqualTo("DRAFT");
    }

    @Test
    void stepsOffTheChainAreRefused() {
        Long id = publishableCall();

        assertThatThrownBy(() -> calls.advance(id, "ACTIVE", "koordinator"))       // skipping ahead
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calls.advance(id, "CANCELLED", "koordinator"))    // not a status at all
                .isInstanceOf(IllegalArgumentException.class);

        publish(id);
        assertThatThrownBy(() -> calls.advance(id, "DRAFT", "koordinator"))        // going backwards
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(status(id)).isEqualTo("PUBLISHED");
    }

    /**
     * The service refuses illegal steps so the screen gets a readable message — but the
     * rule belongs to the database, so it must hold for a caller that goes straight to SQL.
     */
    @Test
    void theDatabaseRefusesAnIllegalStepEvenWithoutTheService() {
        Long id = publishableCall();
        publish(id);

        assertThatThrownBy(() -> jdbc.update("UPDATE call SET status = 'DRAFT' WHERE id = ?", id))
                .hasMessageContaining("недозволена промена");
        assertThatThrownBy(() -> jdbc.update("UPDATE call SET status = 'ARCHIVED' WHERE id = ?", id))
                .hasMessageContaining("недозволена промена");
        assertThat(status(id)).isEqualTo("PUBLISHED");
    }

    // -----------------------------------------------------------------
    // TX.11 — stepping back, and the lifecycle history (V51)
    // -----------------------------------------------------------------

    /** A конкурс driven all the way to ARCHIVED by the coordinator. */
    private Long archivedCall() {
        Long id = publishableCall();
        for (String step : List.of("PUBLISHED", "ACTIVE", "CLOSED", "ARCHIVED")) {
            calls.advance(id, step, "koordinator");
        }
        return id;
    }

    private List<String> history(Long callId) {
        return jdbc.queryForList("""
                SELECT from_status || '>' || to_status || '|' || actor_user || '|' || coalesce(reason, '-')
                  FROM call_status_change WHERE call_id = ? ORDER BY id
                """, String.class, callId);
    }

    /** One statement, so the SET LOCALs and the UPDATE share a transaction. */
    private void updateInOneTransaction(Long callId, String toStatus, String override, String actor, String reason) {
        jdbc.execute("""
                DO $$ BEGIN
                  PERFORM set_config('app.admin_override', '%s', true);
                  PERFORM set_config('app.actor_user', '%s', true);
                  PERFORM set_config('app.call_transition_reason', '%s', true);
                  UPDATE call SET status = '%s' WHERE id = %d;
                END $$""".formatted(override, actor, reason, toStatus, callId));
    }

    @Test
    void everyForwardStepIsRecordedWithItsActor() {
        Long id = archivedCall();

        // call_status_change_tg writes one row per step; a forward step needs no reason.
        assertThat(history(id)).containsExactly(
                "DRAFT>PUBLISHED|koordinator|-",
                "PUBLISHED>ACTIVE|koordinator|-",
                "ACTIVE>CLOSED|koordinator|-",
                "CLOSED>ARCHIVED|koordinator|-");
    }

    @Test
    void aStepTakenInPlainSqlIsStillRecordedAgainstTheSessionUser() {
        Long id = publishableCall();
        publish(id);

        jdbc.update("UPDATE call SET status = 'ACTIVE' WHERE id = ?", id);

        assertThat(history(id)).last().asString().startsWith("PUBLISHED>ACTIVE|" + POSTGRES.getUsername());
    }

    @Test
    void anAccidentalArchiveCanBeTakenBackOneStepAtATime() {
        Long id = archivedCall();

        calls.stepBack(id, "admin", "архивиран по грешка");
        assertThat(status(id)).isEqualTo("CLOSED");
        calls.stepBack(id, "admin", "пријавувањето е сè уште отворено");
        assertThat(status(id)).isEqualTo("ACTIVE");

        assertThat(history(id)).endsWith(
                "ARCHIVED>CLOSED|admin|архивиран по грешка",
                "CLOSED>ACTIVE|admin|пријавувањето е сè уште отворено");
        // ...and forward again, by the ordinary path.
        calls.advance(id, "CLOSED", "koordinator");
        assertThat(status(id)).isEqualTo("CLOSED");
    }

    @Test
    void nothingStepsBackToPublishedOrDraft() {
        Long id = publishableCall();
        publish(id);
        assertThatThrownBy(() -> calls.stepBack(id, "admin", "причина"))
                .hasMessage("admin.calls.stepBack.error.notReversible");

        calls.advance(id, "ACTIVE", "koordinator");
        assertThatThrownBy(() -> calls.stepBack(id, "admin", "причина"))
                .hasMessage("admin.calls.stepBack.error.notReversible");
        assertThat(status(id)).isEqualTo("ACTIVE");
        assertThat(calls.previousStatus("ACTIVE")).isNull();
        assertThat(calls.previousStatus("PUBLISHED")).isNull();
        assertThat(calls.previousStatus("DRAFT")).isNull();
    }

    @Test
    void aStepBackWithoutAReasonIsRefused() {
        Long id = archivedCall();

        assertThatThrownBy(() -> calls.stepBack(id, "admin", "  "))
                .hasMessage("admin.calls.stepBack.error.reason");
        assertThat(status(id)).isEqualTo("ARCHIVED");
    }

    /** call_lifecycle_tg: the override is the only way back, for any writer. */
    @Test
    void theDatabaseRefusesAStepBackWithoutTheOverride() {
        Long id = archivedCall();

        assertThatThrownBy(() -> jdbc.update("UPDATE call SET status = 'CLOSED' WHERE id = ?", id))
                .hasMessageContaining("административно поништување");
        // The hatch alone is not enough: the step must name who took it and why.
        assertThatThrownBy(() -> updateInOneTransaction(id, "CLOSED", "true", "admin", ""))
                .hasMessageContaining("именуван извршител и причина");
        assertThatThrownBy(() -> updateInOneTransaction(id, "CLOSED", "true", "", "причина"))
                .hasMessageContaining("именуван извршител и причина");
        assertThat(status(id)).isEqualTo("ARCHIVED");

        updateInOneTransaction(id, "CLOSED", "true", "admin", "причина");
        assertThat(status(id)).isEqualTo("CLOSED");
    }

    @Test
    void theOverrideDoesNotOpenAnyOtherStep() {
        Long id = archivedCall();

        // Two steps at once, and back into PUBLISHED or DRAFT: refused even with the hatch.
        for (String to : List.of("ACTIVE", "PUBLISHED", "DRAFT")) {
            assertThatThrownBy(() -> updateInOneTransaction(id, to, "true", "admin", "причина"))
                    .hasMessageContaining("недозволена промена");
        }
        assertThat(status(id)).isEqualTo("ARCHIVED");
    }

    @Test
    void theHistoryItselfCannotHoldAnUnexplainedStepBack() {
        Long id = archivedCall();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO call_status_change (call_id, from_status, to_status, actor_user)
                VALUES (?, 'ARCHIVED', 'CLOSED', 'admin')""", id))
                .hasMessageContaining("call_status_change_reason_ck");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO call_status_change (call_id, from_status, to_status, actor_user)
                VALUES (?, 'CLOSED', 'CLOSED', 'admin')""", id))
                .hasMessageContaining("call_status_change_no_self_ck");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO call_status_change (call_id, from_status, to_status, actor_user)
                VALUES (-1, 'DRAFT', 'PUBLISHED', 'admin')"""))
                .hasMessageContaining("call_status_change_call_fk");
    }

    // -----------------------------------------------------------------
    // TX.19 — the English version (Art. 20(1), V50 + V52 call_zenglish_version_tg)
    // -----------------------------------------------------------------

    /** Everything publication needs except the English version (Art. 8 included). */
    private Long untranslatedCall() {
        Long id = draftCall();
        calls.updateArt20Fields(id, "ФИНКИ, УКИМ", "Просек 60%, истражувачки интерес 40%.", null);
        Long csp = addProgramme(id, INF, null);
        mentors.accredit(csp, MENTOR, 3);
        calls.updateProgrammeText(csp, null, "Завршен втор циклус, 300 ЕКТС.", null);
        confirmMentorLists(id);   // Art. 8 (RC.12), so only Art. 20(1) stands in the way
        return id;
    }

    @Test
    void publicationIsRefusedWithoutAnEnglishVersionOfEveryText() {
        Long id = untranslatedCall();

        // Only what is filled in Macedonian is asked for: other_elements, other_fees and the
        // U5 conditions are empty, so they need no English.
        assertThat(calls.missingEnglish(id)).containsExactly(
                new CallService.MissingEnglish(null, "calls.organizerUnit"),
                new CallService.MissingEnglish(null, "calls.selectionCriteria"),
                new CallService.MissingEnglish("INF", "calls.admissionConditions"));
        assertThatThrownBy(() -> calls.advance(id, "PUBLISHED", "koordinator"))
                .hasMessage("calls.error.englishMissing");
        assertThat(status(id)).isEqualTo("DRAFT");
    }

    @Test
    void anEmptyMacedonianTextNeedsNoTranslation() {
        Long id = untranslatedCall();
        calls.updateEnglishText(id, "Call", "FCSE, UKIM", "GPA 60%, research interest 40%.", null);
        calls.updateProgrammeTextEn(calls.programmesOf(id).get(0).getId(), null, "Completed second cycle, 300 ECTS.", null, null);

        assertThat(calls.missingEnglish(id)).isEmpty();
        calls.advance(id, "PUBLISHED", "koordinator");
        assertThat(status(id)).isEqualTo("PUBLISHED");
    }

    /** The rule belongs to the database (call_zenglish_version_tg), so plain SQL meets it too. */
    @Test
    void theDatabaseRefusesPublicationWithoutTheEnglishVersionEvenWithoutTheService() {
        Long id = untranslatedCall();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE call SET status = 'PUBLISHED', published_on = CURRENT_DATE WHERE id = ?", id))
                .hasMessageContaining("англиски јазик (чл. 20(1))")
                .hasMessageContaining("organizer_unit, selection_criteria, INF.admission_conditions");
        assertThat(status(id)).isEqualTo("DRAFT");
    }

    @Test
    void aPublishedCallCannotLoseItsEnglishVersion() {
        Long id = publishableCall();
        publish(id);

        assertThatThrownBy(() -> jdbc.update("UPDATE call SET selection_criteria_en = '  ' WHERE id = ?", id))
                .hasMessageContaining("selection_criteria");
        // ...nor gain a Macedonian text without its English
        assertThatThrownBy(() -> jdbc.update("""
                UPDATE call SET other_elements = 'Пријавите се електронски.', other_elements_en = NULL
                 WHERE id = ?""", id))
                .hasMessageContaining("other_elements");
        // A change to anything else is not this rule's business.
        jdbc.update("UPDATE call SET name = 'Конкурс' WHERE id = ?", id);
    }

    @Test
    void theEnglishVersionIsEditedOnlyWhileDraft() {
        Long id = publishableCall();
        publish(id);

        assertThatThrownBy(() -> calls.updateEnglishText(id, "Call", "FCSE", "Criteria.", null))
                .hasMessageContaining("DRAFT");
        Long csp = calls.programmesOf(id).get(0).getId();
        assertThatThrownBy(() -> calls.updateProgrammeTextEn(csp, null, "Conditions.", null, null))
                .hasMessageContaining("DRAFT");
    }

    @Test
    void aBlankEnglishNameKeepsTheCurrentOne() {
        Long id = draftCall();
        calls.updateEnglishText(id, "  ", null, null, null);

        assertThat(calls.call(id).getNameEn()).isEqualTo("Call 2030/2031");
    }

    // -----------------------------------------------------------------
    // TX.20 — the рок за одлучување по приговори (Art. 30, V46 + V53)
    // -----------------------------------------------------------------

    private Instant appealDeadline(Long id) {
        return calls.call(id).getAppealDeadline();
    }

    @Test
    void aNewCallStatesTheDeadlineForDecidingAppeals() {
        Long id = draftCall();

        var call = calls.call(id);
        assertThat(call.getAppealDecisionDeadline())
                .isAfter(call.getAppealDeadline())
                .isBefore(call.getFinalListDate());
        assertThat(call.effectiveAppealDecisionDeadline()).isEqualTo(call.getAppealDecisionDeadline());
    }

    @Test
    void aCallCannotBeCreatedWithoutIt() {
        Instant t = Instant.now();
        assertThatThrownBy(() -> calls.createCall("2031/2032", "Конкурс", null, "ФИНКИ", LocalDate.now().plusMonths(8),
                t.plusSeconds(86_400), t.plusSeconds(2 * 86_400), t.plusSeconds(3 * 86_400), null,
                t.plusSeconds(4 * 86_400), t.plusSeconds(5 * 86_400)))
                .hasMessage("calls.error.appealDecisionDeadlineRequired");
    }

    /** call_appeal_decision_deadline_ck: after filing closes, no later than the конечна листа. */
    @Test
    void itFallsAfterTheAppealDeadlineAndNoLaterThanTheFinalList() {
        Long id = draftCall();
        Instant appeal = appealDeadline(id);
        Instant finalList = calls.call(id).getFinalListDate();

        assertThatThrownBy(() -> jdbc.update("UPDATE call SET appeal_decision_deadline = ? WHERE id = ?",
                java.sql.Timestamp.from(appeal), id))
                .hasMessageContaining("call_appeal_decision_deadline_ck");
        assertThatThrownBy(() -> jdbc.update("UPDATE call SET appeal_decision_deadline = ? WHERE id = ?",
                java.sql.Timestamp.from(finalList.plusSeconds(1)), id))
                .hasMessageContaining("call_appeal_decision_deadline_ck");

        // the same moment as the конечна листа is allowed: the совет may decide on the day
        jdbc.update("UPDATE call SET appeal_decision_deadline = ? WHERE id = ?", java.sql.Timestamp.from(finalList), id);
        assertThat(calls.call(id).getAppealDecisionDeadline()).isEqualTo(finalList);
    }

    @Test
    void itIsFrozenAtPublicationLikeTheOtherFive() {
        Long id = publishableCall();
        publish(id);

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE call SET appeal_decision_deadline = appeal_decision_deadline + INTERVAL '1 hour' WHERE id = ?", id))
                .hasMessageContaining("cannot be changed once it has been published");
    }

    /** A конкурс from before V41 (or written in plain SQL) states none: the конечна листа bounds it. */
    @Test
    void withoutOneTheFinalListDateIsTheBound() {
        Long id = draftCall();
        jdbc.update("UPDATE call SET appeal_decision_deadline = NULL WHERE id = ?", id);

        var call = calls.call(id);
        assertThat(call.getAppealDecisionDeadline()).isNull();
        assertThat(call.effectiveAppealDecisionDeadline()).isEqualTo(call.getFinalListDate());
    }

    // -----------------------------------------------------------------
    // What a candidate is offered (Art. 20(1) — the published конкурс)
    // -----------------------------------------------------------------

    /**
     * The candidate must only ever be offered a конкурс they can actually submit to.
     * Before this filter every programme ever configured was listed, and the submission
     * trigger refused the draft ones at the very end — after the whole application.
     */
    @Test
    void onlyPublishedOrActiveCallsInsideTheDeadlineAreOffered() {
        // A draft: configured, but not published.
        Long draft = draftCall();
        addProgramme(draft, INF, null);
        assertThat(calls.openProgrammes()).isEmpty();

        // Published: offered.
        calls.updateArt20Fields(draft, "ФИНКИ, УКИМ", "Критериуми.", null);
        mentors.accredit(
                jdbc.queryForObject("SELECT id FROM call_study_program WHERE call_id = ?", Long.class, draft),
                MENTOR, 3);
        publish(draft);
        assertThat(calls.openProgrammes()).hasSize(1);

        // Active: still offered — V1's submission trigger accepts both statuses.
        calls.advance(draft, "ACTIVE", "koordinator");
        assertThat(calls.openProgrammes()).hasSize(1);

        // Closed: gone.
        calls.advance(draft, "CLOSED", "koordinator");
        assertThat(calls.openProgrammes()).isEmpty();
    }

    @Test
    void aCallWhoseSubmissionDeadlineHasPassedIsNotOffered() {
        Long id = draftCall();
        calls.updateArt20Fields(id, "ФИНКИ, УКИМ", "Критериуми.", null);
        mentors.accredit(addProgramme(id, INF, null), MENTOR, 3);
        // The рок is put in the past while the конкурс is still a draft. This fixture used to
        // rewrite the deadlines of a PUBLISHED конкурс to simulate time passing — the very
        // thing V33 now refuses (TX.6), so it goes the one way that remains legal.
        Instant now = Instant.now();
        calls.updateSchedule(id, LocalDate.now().plusMonths(8),
                now.minusSeconds(2 * 86_400), now.minusSeconds(86_400), now.plusSeconds(86_400),
                now.plusSeconds(86_400 + 43_200), now.plusSeconds(2 * 86_400), now.plusSeconds(3 * 86_400));
        publish(id);

        // Art. 30: past the рок за пријавување it is not open, whatever its status.
        assertThat(status(id)).isEqualTo("PUBLISHED");
        assertThat(calls.openProgrammes()).isEmpty();
    }

    /** Art. 20(4): конкурсот се објавува најмалку 5 месеци пред започнувањето на наставата. */
    @Test
    void publicationIsRefusedLessThanFiveMonthsBeforeTeachingStarts() {
        Long id = draftCall("2031/2032", LocalDate.now().plusMonths(2));
        calls.updateArt20Fields(id, "ФИНКИ, УКИМ", "Критериуми.", null);
        mentors.accredit(addProgramme(id, INF, null), MENTOR, 3);
        readyToPublish(id);

        assertThatThrownBy(() -> publish(id))
                .hasMessageContaining("call_published_5_months_ck");
    }

    // ── Art. 8: the Стручен совет confirms the mentor list before publication (RC.12) ─────

    /** Art. 8: „ја потврдува листата на слободни ментори“ — done before every publication. */
    private void confirmMentorLists(Long callId) {
        jdbc.queryForList("SELECT id FROM call_study_program WHERE call_id = ?", Long.class, callId)
                .forEach(csp -> mentors.confirmMentorList(csp, "strucen"));
    }

    @Test
    void publicationNeedsTheBoardsConfirmationOfTheMentorList() {
        Long id = draftCall();
        calls.updateArt20Fields(id, "ФИНКИ, УКИМ", "Критериуми.", null);
        mentors.accredit(addProgramme(id, INF, null), MENTOR, 3);   // not confirmed

        assertThatThrownBy(() -> calls.advance(id, "PUBLISHED", "koordinator"))
                .hasMessage("calls.error.mentorListUnconfirmed");
        // call_mentor_list_confirmed_tg: the database refuses it too
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE call SET status = 'PUBLISHED', published_on = current_date WHERE id = ?", id))
                .hasStackTraceContaining("чл. 8");

        readyToPublish(id);
        calls.advance(id, "PUBLISHED", "koordinator");
        assertThat(status(id)).isEqualTo("PUBLISHED");
    }

    @Test
    void aListChangedAfterConfirmationMustBeConfirmedAgain() {
        Long id = publishableCall();   // confirmed
        Long csp = jdbc.queryForObject("SELECT id FROM call_study_program WHERE call_id = ?", Long.class, id);
        mentors.accredit(csp, MENTOR, 4);

        assertThatThrownBy(() -> calls.advance(id, "PUBLISHED", "koordinator"))
                .hasMessage("calls.error.mentorListUnconfirmed");
    }

    // ── Art. 20(1): the конкурс is published in English too (RC.19) ──────────────────────

    /** Art. 20(1): an English counterpart for every text the конкурс states in Macedonian. */
    private void english(Long callId) {
        calls.updateEnglishVersion(callId, "FINKI, UKIM", "GPA 60%, research interest 40%.",
                "Applications are submitted electronically.");
        jdbc.queryForList("SELECT id FROM call_study_program WHERE call_id = ?", Long.class, callId)
                .forEach(csp -> calls.updateProgrammeTextEn(csp, "Other fees.", "Admission conditions.",
                        "Additional conditions.", "Conditions for the GPA exception."));
    }

    /** Everything publication needs that these tests do not test: Art. 8 and Art. 20(1). */
    private void readyToPublish(Long callId) {
        confirmMentorLists(callId);
        translate(callId);
    }

    @Test
    void publicationNeedsTheEnglishVersion() {
        Long id = draftCall();
        calls.updateArt20Fields(id, "ФИНКИ, УКИМ", "Критериуми.", null);
        mentors.accredit(addProgramme(id, INF, null), MENTOR, 3);
        confirmMentorLists(id);   // everything but the English version

        assertThatThrownBy(() -> calls.advance(id, "PUBLISHED", "koordinator"))
                .hasMessage("calls.error.englishMissing");
        // call_zenglish_version_tg: the database refuses it too
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE call SET status = 'PUBLISHED', published_on = current_date WHERE id = ?", id))
                .hasStackTraceContaining("чл. 20");

        english(id);
        calls.advance(id, "PUBLISHED", "koordinator");
        assertThat(status(id)).isEqualTo("PUBLISHED");
    }

    @Test
    void aProgrammeTextInMacedonianNeedsItsEnglishToo() {
        Long id = draftCall();
        calls.updateArt20Fields(id, "ФИНКИ, УКИМ", "Критериуми.", null);
        Long csp = addProgramme(id, INF, null);
        mentors.accredit(csp, MENTOR, 3);
        confirmMentorLists(id);
        calls.updateEnglishVersion(id, "FINKI, UKIM", "Criteria.", null);
        calls.updateProgrammeText(csp, null, "Услови за запишување.", null);   // no English yet

        assertThatThrownBy(() -> calls.advance(id, "PUBLISHED", "koordinator"))
                .hasMessage("calls.error.englishMissing");

        calls.updateProgrammeTextEn(csp, null, "Admission conditions.", null, null);
        calls.advance(id, "PUBLISHED", "koordinator");
        assertThat(status(id)).isEqualTo("PUBLISHED");
    }

    // -----------------------------------------------------------------
    // TX.6 — the рокови: editable while DRAFT, frozen at publication (V33)
    // -----------------------------------------------------------------

    private static final Instant APRIL = Instant.parse("2032-04-30T21:59:00Z");

    private void reschedule(Long id, Instant submission) {
        calls.updateSchedule(id, LocalDate.of(2032, 10, 1), submission,
                submission.plusSeconds(15 * 86_400), submission.plusSeconds(25 * 86_400),
                submission.plusSeconds(35 * 86_400), submission.plusSeconds(40 * 86_400),
                submission.plusSeconds(130 * 86_400));
    }

    @Test
    void theDeadlinesOfADraftCanBeChanged() {
        Long id = draftCall();

        reschedule(id, APRIL);

        var call = calls.call(id);
        assertThat(call.getSubmissionDeadline()).isEqualTo(APRIL);
        assertThat(call.getPreliminaryListDate()).isEqualTo(APRIL.plusSeconds(15 * 86_400));
        assertThat(call.getAppealDeadline()).isEqualTo(APRIL.plusSeconds(25 * 86_400));
        assertThat(call.getFinalListDate()).isEqualTo(APRIL.plusSeconds(40 * 86_400));
        assertThat(call.getEnrollmentDeadline()).isEqualTo(APRIL.plusSeconds(130 * 86_400));
        assertThat(call.getTeachingStartsOn()).isEqualTo(LocalDate.of(2032, 10, 1));
        // nothing else about the конкурс moved
        assertThat(status(id)).isEqualTo("DRAFT");
        assertThat(call.getName()).isEqualTo("Конкурс 2030/2031");
    }

    /** Art. 30: an edit is held to the same order as a new конкурс. */
    @Test
    void anEditedScheduleMustStillBeInOrder() {
        Long id = draftCall();
        Instant before = calls.call(id).getSubmissionDeadline();

        // приговор before the прелиминарна листа it would be filed against
        assertThatThrownBy(() -> calls.updateSchedule(id, LocalDate.of(2032, 10, 1), APRIL,
                APRIL.plusSeconds(25 * 86_400), APRIL.plusSeconds(15 * 86_400),
                APRIL.plusSeconds(30 * 86_400), APRIL.plusSeconds(40 * 86_400), APRIL.plusSeconds(130 * 86_400)))
                .hasMessageContaining("call_deadline_order_ck");

        assertThat(calls.call(id).getSubmissionDeadline()).isEqualTo(before);
    }

    @Test
    void theDeadlinesCannotBeChangedOncePublished() {
        Long id = publishableCall();
        publish(id);
        Instant before = calls.call(id).getSubmissionDeadline();

        // thrown as a message key, so the screen can say why without translating anything
        assertThatThrownBy(() -> reschedule(id, APRIL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("calls.error.scheduleNotDraft");

        assertThat(calls.call(id).getSubmissionDeadline()).isEqualTo(before);
    }

    /**
     * {@code call_deadlines_draft_only_tg} (V33). The service check above is a courtesy; the
     * rule belongs to the database, so it must hold for a caller that goes straight to SQL —
     * for each of the five рокови, and at every status after DRAFT.
     */
    @Test
    void theDatabaseFreezesEveryDeadlineOfAPublishedCallEvenWithoutTheService() {
        Long id = publishableCall();
        publish(id);

        for (String column : List.of("submission_deadline", "preliminary_list_date", "appeal_deadline",
                "final_list_date", "enrollment_deadline")) {
            // one second later keeps call_deadline_order_ck satisfied, so only V33 can refuse
            assertThatThrownBy(() -> jdbc.update(
                    "UPDATE call SET " + column + " = " + column + " + INTERVAL '1 second' WHERE id = ?", id))
                    .as(column)
                    .hasMessageContaining("cannot be changed once it has been published");
        }

        calls.advance(id, "ACTIVE", "koordinator");
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE call SET submission_deadline = submission_deadline + INTERVAL '1 day' WHERE id = ?", id))
                .hasMessageContaining("status ACTIVE");
    }

    /**
     * The freeze compares values, it does not fire on the column being named: Hibernate names
     * every column in every UPDATE, so a column-scoped trigger would have refused the
     * lifecycle itself (the mistake V27 repaired elsewhere).
     */
    @Test
    void aPublishedCallCanStillBeWrittenWhenItsDeadlinesDoNotMove() {
        Long id = publishableCall();
        publish(id);

        // the same value, named explicitly — exactly what a Hibernate UPDATE does
        assertThat(jdbc.update("UPDATE call SET submission_deadline = submission_deadline, name = 'Конкурс' WHERE id = ?", id))
                .isEqualTo(1);
        calls.advance(id, "ACTIVE", "koordinator");
        calls.advance(id, "CLOSED", "koordinator");
        assertThat(status(id)).isEqualTo("CLOSED");
    }

    /** It is judged by the status the конкурс had, so an edit and the publication can share a statement. */
    @Test
    void aDraftsDeadlinesMayMoveInTheSameStatementThatPublishesIt() {
        Long id = publishableCall();

        assertThat(jdbc.update("""
                UPDATE call SET status = 'PUBLISHED', published_on = CURRENT_DATE,
                                enrollment_deadline = enrollment_deadline + INTERVAL '1 day'
                 WHERE id = ?""", id)).isEqualTo(1);
        assertThat(status(id)).isEqualTo("PUBLISHED");
    }
}
