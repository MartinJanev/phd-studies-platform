package mk.ukim.finki.phd;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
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
import java.sql.ResultSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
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
        freshMigratedDatabase(db);

        POSTGRES.copyFileToContainer(MountableFile.forClasspathResource("db/" + script), "/tmp/" + script);
        ExecResult run = POSTGRES.execInContainer("psql", "-At", "-v", "ON_ERROR_STOP=1",
                "-U", POSTGRES.getUsername(), "-d", db, "-f", "/tmp/" + script);

        List<String> lines = run.getStdout().lines().toList();
        assertThat(run.getExitCode()).as(script + " stopped on an SQL error:\n" + run.getStderr()).isZero();
        assertThat(lines.stream().filter(l -> l.startsWith("FAIL"))).as(script).isEmpty();
        assertThat(lines.stream().filter(l -> l.startsWith("PASS"))).as(script + " ran no checks").isNotEmpty();
    }

    /**
     * Every CHECK, UNIQUE, FOREIGN KEY and EXCLUDE constraint and every trigger in the schema is
     * named by some test, apart from the ratchet in {@code db/untested-constraints.txt} — which
     * may only shrink. See that file's header.
     */
    @Test
    void every_constraint_and_trigger_is_named_by_a_test() throws Exception {
        String url = freshMigratedDatabase("constraint_names");
        Set<String> inSchema = new TreeSet<>();
        try (Connection c = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
             ResultSet rs = c.createStatement().executeQuery("""
                     SELECT conname FROM pg_constraint c JOIN pg_namespace n ON n.oid = c.connamespace
                      WHERE n.nspname = 'public' AND c.contype IN ('c', 'u', 'f', 'x')
                     UNION
                     SELECT tgname FROM pg_trigger WHERE NOT tgisinternal""")) {
            while (rs.next()) inSchema.add(rs.getString(1));
        }

        String tests;
        try (Stream<Path> files = Stream.concat(Files.walk(Path.of("src/test/java")),
                Files.list(Path.of("src/test/resources/db")).filter(p -> p.toString().endsWith(".sql")))) {
            StringBuilder all = new StringBuilder();
            for (Path f : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                all.append(Files.readString(f)).append('\n');
            }
            tests = all.toString();
        }
        Set<String> listed = new TreeSet<>(Files.readAllLines(Path.of("src/test/resources/db/untested-constraints.txt"))
                .stream().map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList());

        Set<String> unnamed = new TreeSet<>();
        for (String name : inSchema) {
            if (!Pattern.compile("\\b" + Pattern.quote(name) + "\\b").matcher(tests).find()) unnamed.add(name);
        }

        Set<String> newlyUntested = new TreeSet<>(unnamed);
        newlyUntested.removeAll(listed);
        Set<String> staleLines = new TreeSet<>(listed);
        staleLines.removeAll(unnamed);
        assertThat(newlyUntested).as("constraints/triggers no test names — write the test, or (for an existing "
                + "gap only) list it in untested-constraints.txt").isEmpty();
        assertThat(staleLines).as("names in untested-constraints.txt that a test now names, or that no longer "
                + "exist — delete these lines").isEmpty();
    }

    /** A new database with every migration applied; returns its JDBC URL. */
    private static String freshMigratedDatabase(String db) throws Exception {
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(), POSTGRES.getPassword())) {
            c.createStatement().execute("DROP DATABASE IF EXISTS " + db);
            c.createStatement().execute("CREATE DATABASE " + db);
        }
        String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + db);
        Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration").load().migrate();
        return url;
    }
}
