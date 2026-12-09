package mk.ukim.finki.phd.web.common;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

/**
 * Picks the Macedonian or the English version of a text the user entered, by the page's
 * language (Art. 20(1), TX.19). Labels come from the message bundles; this is for the
 * конкурс's own texts, which are stored in pairs ({@code selection_criteria} /
 * {@code selection_criteria_en}, V40).
 *
 * <p>Templates call it as {@code ${@bilingual.pick(call.name, call.nameEn)}}.
 *
 * <p>Falls back to Macedonian when there is no English version: a конкурс published before
 * V40 has none, and showing nothing would hide the text from an English reader altogether.
 */
@Component("bilingual")
public class Bilingual {

    public String pick(String mk, String en) {
        boolean english = "en".equals(LocaleContextHolder.getLocale().getLanguage());
        return english && en != null && !en.isBlank() ? en : mk;
    }
}
