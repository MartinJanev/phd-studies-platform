package mk.ukim.finki.phd.model.exceptions;

import java.util.Map;

/**
 * The конечна листа cannot be confirmed yet: the programme still holds candidatures that
 * have not reached a preliminary outcome.
 *
 * <p>The case that matters most is an undecided приговор. Art. 28(1) gives candidates the
 * right to appeal the Art. 27(2) list, Art. 29(2) has the Стручен совет establish the
 * конечна листа afterwards, and Art. 30 puts both рокови on the Конкурс — where
 * {@code call_deadline_order_ck} (V1) requires {@code appeal_deadline < final_list_date}.
 * The конкурс therefore orders appeal decisions before the final list, and confirming while
 * a приговор is open would decide the candidate's fate before their appeal is heard.
 *
 * <p>Applications still in review block it for a plainer reason: the конечна листа is
 * supposed to account for every live candidature, and {@code confirmFinalList} only ever
 * reads the three preliminary outcomes. Anything else would be silently left behind — and
 * since confirmation refuses to run twice, left behind permanently.
 *
 * <p>{@code DRAFT} does not block: an unsubmitted application is not a candidature.
 * Terminal statuses do not block either.
 */
public class FinalListNotReadyException extends RuntimeException {

    private final Map<String, Long> blockingByStatus;

    public FinalListNotReadyException(Map<String, Long> blockingByStatus) {
        super("the programme still has candidatures without a preliminary outcome: " + blockingByStatus);
        this.blockingByStatus = Map.copyOf(blockingByStatus);
    }

    /** How many applications sit in each blocking status — for the message and the screen. */
    public Map<String, Long> blockingByStatus() {
        return blockingByStatus;
    }

    public long total() {
        return blockingByStatus.values().stream().mapToLong(Long::longValue).sum();
    }
}
