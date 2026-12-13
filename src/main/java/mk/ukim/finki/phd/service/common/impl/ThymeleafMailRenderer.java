package mk.ukim.finki.phd.service.common.impl;

import mk.ukim.finki.phd.service.common.MailMessage;
import mk.ukim.finki.phd.service.common.MailRenderer;
import mk.ukim.finki.phd.service.common.NotificationService.Notification;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.ISpringTemplateEngine;

import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders {@code templates/mail/<template>.html} (A42.8e). The template is the only source: the
 * subject is its {@code <title>}, and the plain-text body is its {@code <body>} without the tags,
 * so the two versions of a mail cannot say different things. All wording is in
 * {@code messages*.properties} under {@code mail.*}.
 *
 * <p>There is no web request here, so a mail template cannot use {@code @{...}} links or
 * {@code sec:} attributes.
 */
@Service
public class ThymeleafMailRenderer implements MailRenderer {

    private static final Pattern TITLE = Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL);
    private static final Pattern BODY = Pattern.compile("<body[^>]*>(.*)</body>", Pattern.DOTALL);

    private final ISpringTemplateEngine engine;

    public ThymeleafMailRenderer(ISpringTemplateEngine engine) {
        this.engine = engine;
    }

    @Override
    public MailMessage render(Notification notification, String to) {
        String name = "mail/" + notification.template();
        String html = engine.process(name, new Context(Locale.forLanguageTag(notification.locale()),
                new HashMap<>(notification.params())));
        // Thymeleaf prints a missing key as ??key_mk?? instead of failing; nobody should be mailed that.
        if (html.contains("??mail.")) throw new IllegalStateException("a message key is missing in " + name);

        String subject = HtmlUtils.htmlUnescape(part(TITLE, html, name)).replaceAll("\\s+", " ").strip();
        return new MailMessage(to, subject, toText(part(BODY, html, name)), html);
    }

    private static String part(Pattern p, String html, String name) {
        Matcher m = p.matcher(html);
        if (!m.find()) throw new IllegalStateException(name + " has no " + p.pattern());
        return m.group(1);
    }

    /**
     * Our own templates as plain text: a block ends with an empty line, a {@code <br>} is a line
     * break. Tags go before entities are decoded, so a "&lt;" somebody typed survives.
     */
    private static String toText(String body) {
        String text = body.replaceAll("\\s+", " ")
                .replaceAll("<br\\s*/?>", "\n")
                .replaceAll("</(p|h1|h2|div|li)>", "\n\n")
                .replaceAll("<[^>]+>", "");
        return HtmlUtils.htmlUnescape(text)
                .replaceAll(" *\n *", "\n")
                .replaceAll("\n{3,}", "\n\n")
                .strip();
    }
}
