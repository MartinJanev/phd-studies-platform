-- V18__signature_withdrawal.sql
--
-- A signature on the договор за студирање may be withdrawn — until enrollment, and no
-- further.
--
-- WHY WITHDRAWAL IS ALLOWED AT ALL. Art. 32 names the three parties who sign and says
-- nothing about revoking, and the reason is that before запишување a signature is not yet a
-- legal act with effect: the договор takes effect at enrollment ("При запишувањето,
-- студентите потпишуваат договор за студирање"). A раководител who signed the wrong
-- candidate's договор, or a студент who signed before noticing an error in it, is in the
-- ordinary position of anyone who has prepared but not concluded an agreement. Nothing in
-- the Правилник forbids correcting that, and V6 already treats the three signatures as a
-- precondition to be met rather than as an irreversible sequence.
--
-- This is deliberately NOT the приговор pattern. Art. 28(3) makes an appeal decision
-- конечна in so many words, which is why V8 makes it irreversible in the schema. Art. 32
-- contains no equivalent sentence, so reading finality into a signature would be inventing
-- a rule rather than enforcing one.
--
-- WHERE IT STOPS. Once the application is ENROLLED the picture inverts. V6's
-- enforce_signed_contract_on_enroll checks the three signatures at the moment of the
-- transition and never again, so a DELETE afterwards would leave an ENROLLED student whose
-- договор carries two signatures — the invariant would read as satisfied historically while
-- being false in the table. Art. 32(1) also ties the signing to запишување itself, so after
-- запишување there is no longer a preparatory act to undo. The database therefore refuses
-- it, for every role including SYSTEM_ADMIN: V10's god mode is over transitions only, and
-- its own header lists the regulatory guards it does not cover.
--
-- A genuine post-enrollment correction is a change to the enrollment, not a quiet edit of
-- its evidence — it has to move the application out of ENROLLED first, which is audited.


CREATE OR REPLACE FUNCTION block_signature_change_after_enrollment()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_status TEXT;
BEGIN
    SELECT a.status
      INTO v_status
      FROM study_contract sc
      JOIN application a ON a.id = sc.application_id
     WHERE sc.id = COALESCE(NEW.study_contract_id, OLD.study_contract_id);

    IF v_status = 'ENROLLED' THEN
        RAISE EXCEPTION
            'Art. 32: the signatures on a concluded договор cannot be changed once the student is enrolled'
            USING ERRCODE = 'check_violation';
    END IF;

    IF TG_OP = 'DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF;
END;
$$;

CREATE TRIGGER scs_no_change_after_enrollment_tg
    BEFORE DELETE OR UPDATE ON study_contract_signature
    FOR EACH ROW EXECUTE FUNCTION block_signature_change_after_enrollment();

COMMENT ON TABLE study_contract_signature IS
    'Art. 32(2): раководителот на студиската програма (HEAD), деканот/директорот (DEAN), студентот (STUDENT). A signature may be withdrawn while the договор is still preparatory; once the application is ENROLLED it is frozen (V18).';
