package mk.ukim.finki.phd;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The four rules broken most often ({@code docs/notes/conventions.md} §1), as a build failure
 * instead of a review comment. Plain text scans of {@code src/main} — no Spring, no database,
 * runs in milliseconds.
 *
 * <p>Where code already breaks a rule, the offenders are listed here as a <b>ratchet</b>: the
 * list may shrink, never grow. Fixing one means deleting it from the list in the same change.
 *
 * <p>ponytail: regex over source text, not ArchUnit. It cannot tell an {@code Application}'s
 * {@code setStatus} from a {@code Call}'s, hence the per-file allowlist. Upgrade to ArchUnit if the
 * rules start needing types.
 */
class ProjectRulesTest {

    private static final Path MAIN = Path.of("src/main/java/mk/ukim/finki/phd");
    private static final Path RESOURCES = Path.of("src/main/resources");

    /**
     * Rule 1 — status changes go through ApplicationTransitionService. Other files that call
     * {@code setStatus} do so on something that is not an application's status, or create a row.
     */
    private static final Set<String> MAY_SET_STATUS = Set.of(
            "service/common/impl/ApplicationTransitionServiceImpl.java",   // the funnel itself
            "service/admission/impl/CandidateApplicationServiceImpl.java",    // a new application is created as DRAFT
            "service/common/impl/CallServiceImpl.java",                    // the конкурс lifecycle, guarded by V15
            "service/progress/impl/AnnualReportServiceImpl.java",            // V26's report lifecycle
            "service/activities/impl/ActivityEventTransitionServiceImpl.java", // the Art. 42 event funnel, guarded by V59
            "service/activities/impl/ActivitySubmissionTransitionServiceImpl.java", // the Art. 42 submission funnel, guarded by V60
            "service/activities/impl/CommissionTransitionServiceImpl.java", // the Art. 42 commission funnel, guarded by V77
            "config/DevDataSeeder.java");                           // a fixture, inserted rather than transitioned

    /**
     * Rule 2 — no hardcoded actor role other than the two unambiguous ones. Known offenders,
     * which may only shrink: slice 7 checks and stamps its roles by name (open question #14).
     */
    private static final Map<String, Integer> KNOWN_HARDCODED_ROLES = Map.of(
            "service/progress/impl/AnnualReportServiceImpl.java", 3);


    @Test
    void only_the_funnel_and_the_listed_exceptions_call_setStatus() throws IOException {
        assertThat(filesContaining(Pattern.compile("\\.setStatus\\(")).keySet())
                .as("a new caller of setStatus — route application status through "
                        + "ApplicationTransitionService, or add the file here with the reason")
                .isSubsetOf(MAY_SET_STATUS);
    }

    @Test
    void no_actor_role_is_hardcoded_beyond_candidate_and_system_admin() throws IOException {
        Map<String, Integer> found = filesContaining(
                Pattern.compile("ActorRole\\.(?!CANDIDATE\\b|SYSTEM_ADMIN\\b|values\\b|valueOf\\b)[A-Z_]+"));
        assertRatchet(found, KNOWN_HARDCODED_ROLES, "take the role from CurrentUser");
    }

    /** Rule 3 — a flash message is a key (noticeKey/errorKey), never text. TX.1 burned the list down to zero. */
    @Test
    void no_flash_message_is_hardcoded_text() throws IOException {
        assertThat(filesContaining(Pattern.compile("addFlashAttribute\\(\"(notice|error)\",\\s*\"")))
                .as("use a noticeKey/errorKey and the three bundles").isEmpty();
    }

    /**
     * TX.3 — an exception's own text is never shown to a user; it is often a raw PostgreSQL message.
     * Map it with ErrorKeys, which keeps the text for the log.
     */
    @Test
    void no_exception_text_reaches_the_screen() throws IOException {
        assertThat(filesContaining(Pattern.compile(
                "add(Flash)?Attribute\\(\"\\w+\",\\s*(\\w+\\.getMessage\\(\\)|rootMessage\\()")))
                .as("pass errorKeys.of(e, \"<area>.error.<action>\") instead").isEmpty();
    }

    @Test
    void the_three_message_bundles_have_the_same_keys() throws IOException {
        Set<String> base = keys("messages.properties");
        assertThat(keys("messages_en.properties")).as("messages_en vs messages").isEqualTo(base);
        assertThat(keys("messages_mk.properties")).as("messages_mk vs messages").isEqualTo(base);
    }

    /** Offenders may disappear or drop in count; a new file or a higher count fails. */
    private static void assertRatchet(Map<String, Integer> found, Map<String, Integer> known, String fix) {
        found.forEach((file, count) -> assertThat(count)
                .as(file + " — " + fix + (known.containsKey(file)
                        ? " (known offender; it may only shrink, so lower its count here)"
                        : " (not a known offender)"))
                .isLessThanOrEqualTo(known.getOrDefault(file, 0)));
    }

    private static Map<String, Integer> filesContaining(Pattern p) throws IOException {
        Map<String, Integer> counts = new TreeMap<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                Matcher m = p.matcher(Files.readString(f));
                int n = 0;
                while (m.find()) n++;
                if (n > 0) counts.put(MAIN.relativize(f).toString().replace('\\', '/'), n);
            }
        }
        return counts;
    }

    private static Set<String> keys(String bundle) throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(RESOURCES.resolve(bundle), StandardCharsets.UTF_8)) {
            p.load(r);
        }
        return new TreeSet<>(p.stringPropertyNames());
    }
}
