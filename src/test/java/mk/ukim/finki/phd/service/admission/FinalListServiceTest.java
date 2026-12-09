package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.service.common.ApplicationTransitionService;

import mk.ukim.finki.phd.model.admission.AdmissionList;
import mk.ukim.finki.phd.model.admission.AdmissionListEntry;
import mk.ukim.finki.phd.repository.admission.AdmissionListEntryRepository;
import mk.ukim.finki.phd.repository.admission.AdmissionListRepository;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.model.exceptions.FinalListNotReadyException;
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

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers
class FinalListServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired FinalListService service;
    @Autowired AdmissionListRepository admissionListRepository;
    @Autowired AdmissionListEntryRepository admissionListEntryRepository;
    @Autowired ApplicationTransitionService transitionService;
    @Autowired JdbcTemplate jdbc;

    private Long callStudyProgramId = 1L;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE admission_list_entry, admission_list, mentor_consent, call_study_program_mentor, 
                     mentor, application_status_change, application, call_study_program, candidate, 
                     call, professor, study_program RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Информатика','Informatics',3,180);

            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                               submission_deadline, preliminary_list_date, appeal_deadline,
                               final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2026/2027','Конкурс','Call','PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
                    TIMESTAMPTZ '2030-04-30 23:59+02', TIMESTAMPTZ '2030-05-15 12:00+02',
                    TIMESTAMPTZ '2030-05-25 23:59+02', TIMESTAMPTZ '2030-06-10 12:00+02',
                    TIMESTAMPTZ '2030-09-15 23:59+02', 'ФИНКИ, УКИМ',
                    'Просек и релевантност на истражувачкиот интерес.');

            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                             ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2');

            -- The person and the accreditation are separate rows since V22.
            INSERT INTO professor (id, first_name, last_name, email, title)
            VALUES (1,'Билјана','Тојтовска','biljana@finki.ukim.mk','проф. д-р');
            INSERT INTO mentor (id, professor_id, active) VALUES (1,1,TRUE);

            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots)
            VALUES (1, 1, 5);

            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ана','Стојанова','ana@example.mk', DATE '1998-04-12','MK','NATIONAL_ID','1204998455012'),
                   (2,'Бојан','Петров','bojan@example.mk', DATE '1997-01-10','MK','NATIONAL_ID','1001997455013'),
                   (3,'Вера','Илиева','vera@example.mk', DATE '1996-02-11','MK','NATIONAL_ID','1102996455014');

            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','RANKED', TIMESTAMPTZ '2026-04-20 10:00+02', 1),
                   (2,2,1,'INF-0002','PRELIMINARY_REJECTED', TIMESTAMPTZ '2026-04-21 10:00+02', NULL),
                   (3,3,1,'INF-0003','INELIGIBLE', TIMESTAMPTZ '2026-04-22 10:00+02', NULL);

            INSERT INTO mentor_consent (application_id, mentor_id, stage, granted)
            VALUES (1, 1, 'INITIAL', TRUE);

            -- Art. 26(1), V40: the листи come after the конкурс has closed.
            UPDATE call SET status = 'ACTIVE' WHERE id = 1;
            UPDATE call SET status = 'CLOSED' WHERE id = 1;
            """);

        transitionService.transition(1L, mk.ukim.finki.phd.model.enumerations.ApplicationStatus.PRELIMINARY_ACCEPTED, ActorRole.SP_COUNCIL, "sovet");
    }

    @Test
    void confirm_final_list_transitions_applications_and_creates_entries() {
        AdmissionList list = service.confirmFinalList(callStudyProgramId, ActorRole.DOCTORAL_BOARD, "strucen");

        assertThat(list).isNotNull();
        assertThat(list.getListType()).isEqualTo("FINAL");
        assertThat(list.isPublished()).isFalse();

        // Verify status transitions
        assertThat(getApplicationStatus(1L)).isEqualTo("FINAL_ACCEPTED");
        assertThat(getApplicationStatus(2L)).isEqualTo("FINAL_REJECTED");
        assertThat(getApplicationStatus(3L)).isEqualTo("FINAL_REJECTED");

        // Verify AdmissionListEntry rows
        List<AdmissionListEntry> entries = service.getFinalListEntries(list.getId());
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).getApplication().getId()).isEqualTo(1L);
        // NULL until Slice 3 builds a прелиминарна листа whose ranks can be inherited —
        // see rank_is_left_null_when_there_is_no_preliminary_list_to_inherit_it_from.
        assertThat(entries.get(0).getRank()).isNull();
    }

    /**
     * TX.15: the совет ranks once, across both прелиминарни листи — places 1..slots on the
     * admitted list, the rest on Art. 26(2)'s посебна листа. A candidate admitted on appeal
     * from below the places already has a place in that ranking, and the конечна листа must
     * inherit it; it used to read only the admitted list and leave them unranked. An
     * ineligible candidate was never ranked, so NULL is right for them — never invented.
     */
    @Test
    void a_candidate_admitted_on_appeal_keeps_their_place_from_the_preliminary_ranking() {
        jdbc.execute("""
            INSERT INTO admission_list (id, call_study_program_id, list_type, published, created_at)
            VALUES (10, 1, 'PRELIMINARY_ADMITTED', FALSE, now()), (11, 1, 'PRELIMINARY_REJECTED', FALSE, now());
            INSERT INTO admission_list_entry (admission_list_id, application_id, rank)
            VALUES (10, 1, 1), (11, 2, 2), (11, 3, NULL);
            -- Candidate 2's appeal is upheld: a mentor with an initial consent, then admitted.
            UPDATE application SET proposed_mentor_id = 1 WHERE id = 2;
            INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (2, 1, 'INITIAL', TRUE);
            """);
        transitionService.transition(2L, mk.ukim.finki.phd.model.enumerations.ApplicationStatus.PRELIMINARY_ACCEPTED,
                ActorRole.SYSTEM_ADMIN, "admin");

        AdmissionList list = service.confirmFinalList(callStudyProgramId, ActorRole.DOCTORAL_BOARD, "strucen");

        assertThat(admissionListEntryRepository.findByAdmissionListId(list.getId()))
                .extracting(e -> e.getApplication().getId(), AdmissionListEntry::getRank)
                .containsExactlyInAnyOrder(tuple(1L, 1), tuple(2L, 2));
    }

    @Test
    void confirm_final_list_wrong_role_is_refused_by_the_database_not_by_a_java_check() {
        // The Java role check is gone on purpose: allowed_transition (V2) restricts every
        // FINAL_* edge to DOCTORAL_BOARD, so a second check could only ever disagree with it
        // — and did, by rejecting SYSTEM_ADMIN whom V10 grants every transition.
        assertThatThrownBy(() ->
                service.confirmFinalList(callStudyProgramId, ActorRole.ADMIN_OFFICE, "sluzba"))
                .isInstanceOf(TransitionNotAllowedException.class);

        // and the whole confirmation rolls back with it — no half-built list
        assertThat(getApplicationStatus(1L)).isEqualTo("PRELIMINARY_ACCEPTED");
        assertThat(admissionListRepository.findByCallStudyProgramIdAndListType(callStudyProgramId, "FINAL"))
                .isEmpty();
    }

    @Test
    void only_the_board_may_author_final_statuses_in_the_transition_guard() {
        // Authority: allowed_transition + enforce_status_transition trigger (V2).
        assertThatThrownBy(() ->
                transitionService.transition(1L, ApplicationStatus.FINAL_ACCEPTED, ActorRole.ADMIN_OFFICE, "sluzba"))
                .isInstanceOf(TransitionNotAllowedException.class);
        assertThat(getApplicationStatus(1L)).isEqualTo("PRELIMINARY_ACCEPTED");
    }

    @Test
    void confirm_final_list_twice_is_refused() {
        service.confirmFinalList(callStudyProgramId, ActorRole.DOCTORAL_BOARD, "strucen");

        assertThatThrownBy(() ->
                service.confirmFinalList(callStudyProgramId, ActorRole.DOCTORAL_BOARD, "strucen"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void publish_final_list_sets_published_metadata_and_enforces_immutability() {
        service.confirmFinalList(callStudyProgramId, ActorRole.DOCTORAL_BOARD, "strucen");

        AdmissionList published = service.publishFinalList(callStudyProgramId, "strucen");
        assertThat(published.isPublished()).isTrue();
        assertThat(published.getPublishedBy()).isEqualTo("strucen");
        assertThat(published.getPublishedAt()).isNotNull();

        // The previous version of this test updated list_type to 'FINAL_EDITED' and asserted
        // isInstanceOf(Exception.class). 'FINAL_EDITED' violates admission_list_type_ck, so
        // the UPDATE died on the CHECK before block_change_to_published_list was ever
        // consulted — the test passed with the trigger dropped. Update a column the CHECK
        // permits, and assert the trigger's own message.
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE admission_list SET published_by = 'someone-else' WHERE id = ?", published.getId()))
                .hasStackTraceContaining("a published list is immutable");

        assertThat(jdbc.queryForObject(
                "SELECT published_by FROM admission_list WHERE id = ?", String.class, published.getId()))
                .isEqualTo("strucen");
    }

    @Test
    void the_entries_of_a_published_list_are_frozen_too() {
        // Art. 29(3), invariant 3. This is the one that matters in practice: freezing the
        // list row while its rows stay editable would let a конечна листа change quietly.
        AdmissionList list = service.confirmFinalList(callStudyProgramId, ActorRole.DOCTORAL_BOARD, "strucen");
        Long entryId = service.getFinalListEntries(list.getId()).get(0).getId();
        service.publishFinalList(callStudyProgramId, "strucen");

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE admission_list_entry SET note = 'edited' WHERE id = ?", entryId))
                .hasStackTraceContaining("entries of a published list are immutable");
        assertThatThrownBy(() -> jdbc.update(
                "DELETE FROM admission_list_entry WHERE id = ?", entryId))
                .hasStackTraceContaining("entries of a published list are immutable");

        assertThat(service.getFinalListEntries(list.getId())).hasSize(1);
    }

    @Test
    void final_list_entries_are_fetched_deeply_enough_for_the_board_screen_to_render() {
        AdmissionList list = service.confirmFinalList(callStudyProgramId, ActorRole.DOCTORAL_BOARD, "strucen");

        List<AdmissionListEntry> entries = service.getFinalListEntries(list.getId());

        // board/detail.html renders entry.application.applicationCode after the transaction
        // has closed (open-in-view=false), so a lazy proxy here is a white-label error.
        //
        // Note this must touch a REAL field. getApplication().getId() does NOT catch it:
        // Hibernate serves the identifier straight off the proxy without initialising it,
        // which is exactly why this bug reached the browser with the suite green.
        assertThat(entries).isNotEmpty();
        entries.forEach(entry ->
                assertThat(entry.getApplication().getApplicationCode()).isNotBlank());
    }

    @Test
    void an_undecided_приговор_blocks_the_final_list() {
        // Art. 28(1) -> 29(2), and V1's call_deadline_order_ck already puts appeal_deadline
        // before final_list_date. Confirming here would decide this candidate's fate before
        // their приговор was heard — and permanently, since confirmation refuses to run twice.
        transitionService.transition(2L, ApplicationStatus.APPEAL_SUBMITTED, ActorRole.CANDIDATE, "bojan");

        assertThatThrownBy(() ->
                service.confirmFinalList(callStudyProgramId, ActorRole.DOCTORAL_BOARD, "strucen"))
                .isInstanceOf(FinalListNotReadyException.class)
                .hasMessageContaining("APPEAL_SUBMITTED");

        assertThat(admissionListRepository.findByCallStudyProgramIdAndListType(callStudyProgramId, "FINAL"))
                .isEmpty();
        // the candidate who was about to be dropped is untouched
        assertThat(getApplicationStatus(2L)).isEqualTo("APPEAL_SUBMITTED");
        // and so is everyone else — nothing was half-finalised
        assertThat(getApplicationStatus(1L)).isEqualTo("PRELIMINARY_ACCEPTED");
    }

    @Test
    void the_database_refuses_an_early_final_list_even_without_the_service() {
        // V19 is the authority; the service check only makes it legible.
        transitionService.transition(2L, ApplicationStatus.APPEAL_SUBMITTED, ActorRole.CANDIDATE, "bojan");

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO admission_list (call_study_program_id, list_type, published)
                VALUES (?, 'FINAL', FALSE)
                """, callStudyProgramId))
                .hasStackTraceContaining("cannot be established while candidatures are unresolved");
    }

    @Test
    void rank_is_left_null_when_there_is_no_preliminary_list_to_inherit_it_from() {
        // Slice 3 has not built the прелиминарна листа yet, so there is nothing to inherit.
        // Numbering by applicationCode would publish arrival order dressed up as merit.
        AdmissionList list = service.confirmFinalList(callStudyProgramId, ActorRole.DOCTORAL_BOARD, "strucen");

        assertThat(service.getFinalListEntries(list.getId()))
                .singleElement()
                .satisfies(entry -> assertThat(entry.getRank()).isNull());
    }

    private String getApplicationStatus(Long id) {
        return jdbc.queryForObject("SELECT status FROM application WHERE id = ?", String.class, id);
    }
}
