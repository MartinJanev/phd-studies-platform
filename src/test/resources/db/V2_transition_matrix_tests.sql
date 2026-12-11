-- The full transition matrix for V2's guard: every (from, to, role) over application_status ×
-- application_status × actor_role, checked against allowed_transition. Run by SqlScriptTest.
--
--   * A triple that is NOT a row of allowed_transition must be refused.
--   * A triple that IS a row must not be refused as an illegal edge. Other gates may still
--     refuse it — mentor capacity (V3), the contract (V6), list readiness (V19/V21), a
--     required reason — and those are counted, not failed: they are tested where they live.
--
-- Each attempt puts an application at `from` (matrix_seed, below), makes the move, and is
-- always rolled back, so every triple starts from the same state.

CREATE TEMP TABLE matrix_result (line text);

-- Art. 32(2), V42: a DEAN signature is the dean's own, so its signer is a DEAN account.
INSERT INTO app_user (username, password_hash, full_name, email, role, active)
VALUES ('matrix', 'x', 'Декан', 'matrix@e.mk', 'DEAN', TRUE);
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (1, 'INF', 'Информатика', 'Informatics', 3, 180);
-- Far-future dates: no window check (V1 submission, V16 appeal, V17 enrollment) can expire.
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                  enrollment_deadline, selection_criteria)
VALUES (1, '2098/2099', 'Конкурс', 'Call', 'PUBLISHED', DATE '2098-03-01', DATE '2098-10-01',
        TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02',
        TIMESTAMPTZ '2098-05-25 23:59+02', TIMESTAMPTZ '2098-06-10 12:00+02',
        TIMESTAMPTZ '2098-09-15 23:59+02', 'Просек и релевантност на истражувачкиот интерес.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (1, 1, 1, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
VALUES (1, 'Ана', 'Стојанова', 'ana@example.mk', DATE '1998-04-12', 'MK', 'NATIONAL_ID', '1204998455012');
-- An accredited mentor, so the acceptance gates (V3) are satisfiable. Since V22 the person
-- lives on professor; V23 seeds the catalogue, so this one takes id 901.
-- V55 seeds the elaborate's mentors (ids 1-46); this script uses its own.
DELETE FROM mentor;
INSERT INTO professor (id, first_name, last_name, email, title)
VALUES (901, 'Билјана', 'Тојтовска', 'b.matrix@finki.ukim.mk', 'проф. д-р');
INSERT INTO mentor (id, professor_id) VALUES (1, 901);
INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1, 1, 5);

-- Puts application 999 at status `f`. Most statuses are inserted directly; the two that
-- need records referencing the application first (consents, a signed contract) are built
-- the legal way: inserted one step earlier, then moved by SYSTEM_ADMIN, which V10 grants
-- every edge. Raises if `f` cannot be reached.
CREATE FUNCTION matrix_seed(f text) RETURNS void LANGUAGE plpgsql AS $fn$
DECLARE
    base text := CASE f WHEN 'PRELIMINARY_ACCEPTED' THEN 'RANKED'
                        WHEN 'ENROLLED'             THEN 'FINAL_ACCEPTED'
                        ELSE f END;
BEGIN
    INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status,
                             submitted_at, proposed_mentor_id)
    VALUES (999, 1, 1,
            CASE WHEN base IN ('DRAFT', 'WITHDRAWN') THEN NULL ELSE 'INF-2098-0999' END, base,
            CASE WHEN base IN ('DRAFT', 'WITHDRAWN') THEN NULL ELSE TIMESTAMPTZ '2098-04-20 10:00+02' END,
            1);
    IF base = f THEN RETURN; END IF;

    INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (999, 1, 'INITIAL', TRUE);
    IF f = 'ENROLLED' THEN
        INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (999, 1, 'FINAL', TRUE);
        INSERT INTO study_contract (application_id, contract_number) VALUES (999, 'C-2098-0999');
        INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by)
            SELECT id, r, 'matrix' FROM study_contract, unnest(ARRAY['STUDENT', 'HEAD', 'DEAN']) AS r
             WHERE application_id = 999;
    END IF;
    PERFORM set_config('app.actor_role', 'SYSTEM_ADMIN', true);
    PERFORM set_config('app.actor_user', 'matrix-seed', true);
    UPDATE application SET status = f WHERE id = 999;
END $fn$;

DO $$
DECLARE
    f text; t text; r text;
    allowed boolean;
    msg text;
    checked int := 0; refused_illegal int := 0; gated int := 0; moved int := 0;
    not_seedable text[] := '{}';
BEGIN
    FOR f IN SELECT code FROM application_status ORDER BY sort_order LOOP
        -- Can an application sit at `f` at all, inserted directly?
        BEGIN
            PERFORM matrix_seed(f);
            RAISE EXCEPTION 'matrix_rollback';
        EXCEPTION WHEN others THEN
            IF SQLERRM <> 'matrix_rollback' THEN
                not_seedable := not_seedable || f;
                CONTINUE;
            END IF;
        END;

        FOR t IN SELECT code FROM application_status WHERE code <> f ORDER BY sort_order LOOP
            FOR r IN SELECT code FROM actor_role ORDER BY code LOOP
                allowed := EXISTS (SELECT 1 FROM allowed_transition
                                    WHERE from_status = f AND to_status = t AND actor_role = r);
                BEGIN
                    PERFORM matrix_seed(f);
                    PERFORM set_config('app.actor_role', r, true);
                    PERFORM set_config('app.actor_user', 'matrix', true);
                    PERFORM set_config('app.transition_reason',
                                       (SELECT min(code) FROM application_rejection_reason), true);
                    UPDATE application SET status = t WHERE id = 999;
                    RAISE EXCEPTION 'matrix_rollback';
                EXCEPTION WHEN others THEN
                    msg := SQLERRM;
                END;
                checked := checked + 1;

                IF msg = 'matrix_rollback' THEN
                    moved := moved + 1;
                    IF NOT allowed THEN
                        INSERT INTO matrix_result VALUES (format(
                            'FAIL   %s -> %s by %s was accepted, but it is not a row of allowed_transition', f, t, r));
                    END IF;
                ELSIF msg LIKE 'illegal transition%' THEN
                    refused_illegal := refused_illegal + 1;
                    IF allowed THEN
                        INSERT INTO matrix_result VALUES (format(
                            'FAIL   %s -> %s by %s is in allowed_transition, yet refused as illegal', f, t, r));
                    END IF;
                ELSE
                    gated := gated + 1;
                END IF;
            END LOOP;
        END LOOP;
    END LOOP;

    INSERT INTO matrix_result VALUES (format(
        'PASS   matrix: %s triples — %s moved, %s refused as illegal edges, %s refused by another gate',
        checked, moved, refused_illegal, gated));
    IF cardinality(not_seedable) > 0 THEN
        INSERT INTO matrix_result VALUES (format(
            'FAIL   statuses an application cannot be inserted at, so their rows were not checked: %s',
            not_seedable));
    END IF;
END $$;

SELECT line FROM matrix_result ORDER BY line LIKE 'PASS%' DESC, line;
