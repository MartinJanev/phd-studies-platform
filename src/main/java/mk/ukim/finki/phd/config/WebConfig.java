package mk.ukim.finki.phd.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;
import org.springframework.web.servlet.i18n.SessionLocaleResolver;

import java.util.Locale;

/**
 * Web MVC configuration. i18n is set up here: the UI defaults to Macedonian, and
 * {@code ?lang=en} / {@code ?lang=mk} switches it. All user-facing strings come from
 * {@code messages*.properties} via {@code #{...}} keys — never hardcoded (CLAUDE.md).
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    // Locale.of(...) is Java 19+; we target Java 17.
    private static final Locale MACEDONIAN = new Locale("mk");

    @Bean
    public LocaleResolver localeResolver() {
        SessionLocaleResolver resolver = new SessionLocaleResolver();
        resolver.setDefaultLocale(MACEDONIAN);
        return resolver;
    }

    @Bean
    public LocaleChangeInterceptor localeChangeInterceptor() {
        LocaleChangeInterceptor interceptor = new LocaleChangeInterceptor();
        interceptor.setParamName("lang");
        return interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(localeChangeInterceptor());
    }
}
