package mk.ukim.finki.phd.service.common;

import org.springframework.security.access.AccessDeniedException;

import java.util.Set;

/**
 * The study programmes one actor may act on — the answer {@link ProgrammeAccess} gives.
 *
 * @param unrestricted    the actor's role is not bound to a programme, so every programme is theirs
 * @param studyProgramIds otherwise, exactly these; empty means nothing at all
 */
public record ProgrammeScope(boolean unrestricted, Set<Long> studyProgramIds) {

    public static ProgrammeScope everything() {
        return new ProgrammeScope(true, Set.of());
    }

    public static ProgrammeScope only(Set<Long> studyProgramIds) {
        return new ProgrammeScope(false, Set.copyOf(studyProgramIds));
    }

    public boolean covers(Long studyProgramId) {
        return unrestricted || studyProgramIds.contains(studyProgramId);
    }

    /** For a single record: refuse rather than filter. Spring Security answers it as 403. */
    public void require(Long studyProgramId) {
        if (!covers(studyProgramId)) {
            throw new AccessDeniedException("not assigned to study programme " + studyProgramId);
        }
    }
}
