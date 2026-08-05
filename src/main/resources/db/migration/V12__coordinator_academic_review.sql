-- V12__coordinator_academic_review.sql
--
-- Lets the КООРДИНАТОР perform the same academic-review transitions as the СОВЕТ.
--
-- WHY: the professor's specification says both, in different places, and does not
-- reconcile them:
--   * the validation section: "Координатор на студиската програма проверува:
--     соодветност на претходни студии; просек; исполнетост на дополнителни критериуми;
--     усогласеност со ментор/област" — i.e. exactly the U2/U4/U5 judgements;
--   * the use-case list: "За совет на студиска програма: Академска проверка на
--     кандидатура; Оцена на исполнетост на услови; Рангирање кандидати; Утврдување
--     прелиминарна листа";
--   * workflow Фаза 3: "Совет/комисија врши академска проверка" — the coordinator does
--     not appear in the workflow at all.
--
-- Rather than guess which is authoritative, both roles are permitted. Nobody is blocked
-- while the question is open, and no screen has to be rewritten whichever way it settles.
--
-- HOW WE WILL DECIDE IT LATER — from evidence, not interpretation. Every transition
-- records the role that performed it, so after real use:
--
--     SELECT actor_role, to_status, count(*)
--       FROM application_status_change GROUP BY 1, 2;
--
-- shows who actually does this work. Narrowing is then one migration deleting the rows
-- for the role that turned out not to be responsible, plus one line in SecurityConfig.
-- That stays true only while services take the acting role from CurrentUser instead of
-- hardcoding it — see the rule in docs/notes/work-split.md.
--
-- MOST LIKELY TO BE NARROWED: deciding appeals. Фаза 5 says "Советот разгледува и
-- одлучува", and Art. 28(2) has the приговор submitted to the совет — so the two
-- APPEAL_SUBMITTED rows below are the first candidates for removal.

INSERT INTO allowed_transition (from_status, to_status, actor_role, requires_reason)
SELECT at.from_status, at.to_status, 'COORDINATOR', at.requires_reason
FROM allowed_transition at
WHERE at.actor_role = 'SP_COUNCIL'
  AND NOT EXISTS (
      SELECT 1 FROM allowed_transition existing
       WHERE existing.from_status = at.from_status
         AND existing.to_status   = at.to_status
         AND existing.actor_role  = 'COORDINATOR'
  );
