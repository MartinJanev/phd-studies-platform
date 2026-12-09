-- inspect.sql — dump the whole demo state in one go.
--
--   docker exec -i phd-db psql -U phd -d phd < demo/sql/inspect.sql
--
-- Read-only. Run it any time you want to know where things stand — before the demo, or
-- mid-demo if you have lost track of who is at which stage.

\echo '════════════ КОНКУРСИ ════════════'
SELECT c.id, c.academic_year, c.status, c.published_on,
       c.submission_deadline::date AS submission, c.appeal_deadline::date AS appeal,
       c.enrollment_deadline::date AS enrollment
  FROM call c ORDER BY c.id;

\echo '════════════ STUDY PROGRAMMES ON EACH КОНКУРС ════════════'
\echo '(csp = call_study_program id — the number in /council/programmes/<id> URLs)'
SELECT csp.id AS csp, c.academic_year, sp.code, csp.available_slots AS places,
       csp.gpa_min, csp.gpa_min_exception AS art21_exception, csp.ects_min,
       (SELECT count(*) FROM call_study_program_mentor m WHERE m.call_study_program_id = csp.id) AS mentors,
       (SELECT count(*) FROM application a WHERE a.call_study_program_id = csp.id) AS applications
  FROM call_study_program csp
  JOIN call c ON c.id = csp.call_id
  JOIN study_program sp ON sp.id = csp.study_program_id
 ORDER BY c.id, sp.code;

\echo '════════════ LOGINS ════════════'
SELECT u.username, u.role, u.full_name, u.can_act_as_any_role AS can_switch_role
  FROM app_user u ORDER BY u.role, u.username;

\echo '════════════ WHO COORDINATES WHICH PROGRAMME (V36) ════════════'
SELECT u.username, u.role, sp.code AS programme, a.assigned_by, a.assigned_at::date AS assigned_on
  FROM app_user u
  JOIN actor_role r ON r.code = u.role AND r.programme_scoped
  LEFT JOIN app_user_study_program a ON a.app_user_id = u.id
  LEFT JOIN study_program sp ON sp.id = a.study_program_id
 ORDER BY u.username, sp.code;

\echo '════════════ MENTORS AND THEIR ACCREDITATION (Art. 20(3)) ════════════'
SELECT m.id, m.academic_title || ' ' || m.first_name || ' ' || m.last_name AS mentor,
       m.active, c.academic_year, sp.code, cspm.slots AS mentor_places,
       (SELECT count(*) FROM application a
         WHERE a.proposed_mentor_id = m.id AND a.call_study_program_id = csp.id
           AND a.status IN ('PRELIMINARY_ACCEPTED','FINAL_ACCEPTED','ENROLLED')) AS taken
  FROM mentor m
  LEFT JOIN call_study_program_mentor cspm ON cspm.mentor_id = m.id
  LEFT JOIN call_study_program csp ON csp.id = cspm.call_study_program_id
  LEFT JOIN call c ON c.id = csp.call_id
  LEFT JOIN study_program sp ON sp.id = csp.study_program_id
 ORDER BY m.id, c.academic_year, sp.code;

\echo '════════════ CANDIDATURES ════════════'
SELECT a.id, sp.code AS prog, c.academic_year, a.application_code, a.status,
       ca.first_name || ' ' || ca.last_name AS candidate, a.eligibility_outcome
  FROM application a
  JOIN candidate ca ON ca.id = a.candidate_id
  JOIN call_study_program csp ON csp.id = a.call_study_program_id
  JOIN call c ON c.id = csp.call_id
  JOIN study_program sp ON sp.id = csp.study_program_id
 ORDER BY c.academic_year, sp.code, a.status, a.id;

\echo '════════════ PRIOR EDUCATION (what Art. 21 is computed from) ════════════'
SELECT a.application_code, pe.kind, pe.ects, pe.gpa, pe.taught_in_english AS english
  FROM prior_education pe
  JOIN application a ON a.id = pe.application_id
 ORDER BY a.application_code, pe.kind;

\echo '════════════ LISTS (Art. 26, 29) ════════════'
SELECT al.id, sp.code AS prog, c.academic_year, al.list_type, al.published, al.published_by,
       (SELECT count(*) FROM admission_list_entry e WHERE e.admission_list_id = al.id) AS entries
  FROM admission_list al
  JOIN call_study_program csp ON csp.id = al.call_study_program_id
  JOIN call c ON c.id = csp.call_id
  JOIN study_program sp ON sp.id = csp.study_program_id
 ORDER BY c.academic_year, sp.code, al.list_type;

\echo '════════════ WHAT THE PUBLIC WOULD SEE (Art. 26(3) — шифра only) ════════════'
SELECT * FROM published_admission_list;

\echo '════════════ APPEALS (Art. 28) ════════════'
SELECT ap.id, a.application_code, ap.appeal_type_code, ap.preliminary_status,
       ap.decision, ap.decided_by, ap.submitted_at::date
  FROM appeal ap JOIN application a ON a.id = ap.application_id ORDER BY ap.id;

\echo '════════════ ENROLLMENT (Art. 32) ════════════'
SELECT a.application_code, sc.contract_number,
       (SELECT string_agg(s.signatory_role, ', ' ORDER BY s.signatory_role)
          FROM study_contract_signature s WHERE s.study_contract_id = sc.id) AS signed_by,
       ds.matriculation_number
  FROM study_contract sc
  JOIN application a ON a.id = sc.application_id
  LEFT JOIN doctoral_student ds ON ds.application_id = a.id
 ORDER BY a.application_code;

\echo '════════════ AUDIT TRAIL — last 15 status changes ════════════'
SELECT a.application_code, h.from_status, h.to_status, h.actor_role, h.actor_user,
       h.reason_code, h.changed_at
  FROM application_status_change h
  JOIN application a ON a.id = h.application_id
 ORDER BY h.changed_at DESC LIMIT 15;
