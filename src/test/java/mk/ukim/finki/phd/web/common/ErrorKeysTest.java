package mk.ukim.finki.phd.web.common;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/** TX.3: what a user is shown when an action fails. Pure — no Spring context, no database. */
class ErrorKeysTest {

    private final ErrorKeys keys;

    ErrorKeysTest() {
        StaticMessageSource bundle = new StaticMessageSource();
        bundle.addMessage("annual.error.notEditable", Locale.ROOT, "not editable");
        bundle.addMessage("constraint.call_deadline_order_ck", Locale.ROOT, "deadlines out of order");
        keys = new ErrorKeys(bundle);
    }

    @Test
    void a_service_that_throws_a_key_gets_that_key() {
        assertThat(keys.of(new IllegalStateException("annual.error.notEditable"), "fallback"))
                .isEqualTo("annual.error.notEditable");
    }

    @Test
    void a_violated_constraint_with_a_message_of_its_own_is_named_even_when_wrapped() {
        var db = new RuntimeException(
                "ERROR: new row for relation \"call\" violates check constraint \"call_deadline_order_ck\"");
        var wrapped = new DataIntegrityViolationException("could not execute statement", db);

        assertThat(keys.of(wrapped, "fallback")).isEqualTo("constraint.call_deadline_order_ck");
    }

    @Test
    void raw_database_text_is_never_the_answer() {
        var db = new RuntimeException(
                "ERROR: insert or update on table \"x\" violates foreign key constraint \"x_secret_fk\"");

        assertThat(keys.of(db, "calls.error.create")).isEqualTo("calls.error.create");
    }

    @Test
    void a_dotted_message_that_is_not_a_key_is_not_mistaken_for_one() {
        assertThat(keys.of(new IllegalStateException("java.lang.NullPointerException"), "fallback"))
                .isEqualTo("fallback");
    }

    @Test
    void an_exception_without_a_message_gets_the_fallback() {
        assertThat(keys.of(new NullPointerException(), "fallback")).isEqualTo("fallback");
    }
}
