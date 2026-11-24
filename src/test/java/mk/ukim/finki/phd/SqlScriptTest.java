package mk.ukim.finki.phd;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the constraint scripts in {@code src/test/resources/db/V*_tests.sql} as part of the build.
 * Each one gets its own fresh database, migrated by Flyway with every migration the app runs,
 * and is executed by {@code psql} inside the container — the tool the scripts were written for,
 * so their {@code \echo} lines and {@code $$} bodies run exactly as they do by hand.
 *
 * <p>The scripts print one {@code PASS …} or {@code FAIL …} row per check. A {@code FAIL} row, any
 * SQL error, or a script that runs no check at all fails the test. {@code expect_reject} reports
 * an error in SQLSTATE class 42 (syntax, wrong column count, undefined column) as a FAIL: a check
 * whose own SQL is broken would otherwise "pass" by being rejected for the wrong reason.
 *
 * <p>Before this test existed nothing ran them, and four of the eight had stopped working.
 */
@Testcontainers
class SqlScriptTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    static Stream<String> scripts() throws IOException {
        try (Stream<Path> files = Files.list(Path.of("src/test/resources/db"))) {
            return files.map(p -> p.getFileName().toString())
                    .filter(n -> n.matches("V\\d+_.*_tests\\.sql"))
                    .sorted().toList().stream();
        }
    }

    @ParameterizedTest
    @MethodSource("scripts")
    void every_check_in_the_script_passes(String script) throws Exception {
        String db = script.replaceAll("\\W", "_").toLowerCase();
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(), POSTGRES.getPassword())) {
            c.createStatement().execute("DROP DATABASE IF EXISTS " + db);
            c.createStatement().execute("CREATE DATABASE " + db);
        }
        String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + db);
        Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration").load().migrate();

        POSTGRES.copyFileToContainer(MountableFile.forClasspathResource("db/" + script), "/tmp/" + script);
        ExecResult run = POSTGRES.execInContainer("psql", "-At", "-v", "ON_ERROR_STOP=1",
                "-U", POSTGRES.getUsername(), "-d", db, "-f", "/tmp/" + script);

        List<String> lines = run.getStdout().lines().toList();
        assertThat(run.getExitCode()).as(script + " stopped on an SQL error:\n" + run.getStderr()).isZero();
        assertThat(lines.stream().filter(l -> l.startsWith("FAIL"))).as(script).isEmpty();
        assertThat(lines.stream().filter(l -> l.startsWith("PASS"))).as(script + " ran no checks").isNotEmpty();
    }
}
