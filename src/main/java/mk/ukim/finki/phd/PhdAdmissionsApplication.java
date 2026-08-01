package mk.ukim.finki.phd;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Doctoral (third-cycle) admissions system for FINKI, UKIM.
 *
 * <p>Standalone service with its own database and Flyway migrations
 * (see CLAUDE.md, the standalone-database decision). The schema is the
 * primary deliverable; migrations live in {@code src/main/resources/db/migration}.
 */
@SpringBootApplication
public class PhdAdmissionsApplication {

    public static void main(String[] args) {
        SpringApplication.run(PhdAdmissionsApplication.class, args);
    }
}
