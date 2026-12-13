-- Art. 20(3) and (5). A reservation invalidates older capacity snapshots.
CREATE TABLE call_admission_capacity_lock (
    call_id BIGINT PRIMARY KEY,
    CONSTRAINT call_admission_capacity_lock_call_fk FOREIGN KEY (call_id) REFERENCES call (id) ON DELETE CASCADE
);

-- Write the lock row: READ COMMITTED sees the preceding reservation after it waits, while
-- REPEATABLE READ must retry if its snapshot predates that write. A row lock alone would
-- let the older snapshot count stale reservations. Resolve the call before writing so a
-- cascading accreditation deletion also works when its programme is already gone.
CREATE OR REPLACE FUNCTION lock_call_admission_capacity(p_call_study_program_id BIGINT) RETURNS BIGINT
LANGUAGE plpgsql VOLATILE AS $$
DECLARE
    v_call_id BIGINT;
BEGIN
    SELECT call_id INTO v_call_id FROM call_study_program WHERE id = p_call_study_program_id;
    IF v_call_id IS NOT NULL THEN
        INSERT INTO call_admission_capacity_lock (call_id) VALUES (v_call_id)
        ON CONFLICT (call_id) DO UPDATE SET call_id = EXCLUDED.call_id;
    END IF;
    RETURN v_call_id;
END;
$$;
