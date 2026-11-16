package com.dev.lib.i18n;

import com.dev.lib.util.StringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.web.servlet.LocaleResolver;

import java.util.List;
import java.util.Locale;

public class HeaderLocaleResolver implements LocaleResolver {

    private static final Locale DEFAULT_LOCALE = Locale.SIMPLIFIED_CHINESE;

    private static final List<Locale> SUPPORTED_LANGUAGES = List.of(Locale.CHINESE, Locale.ENGLISH);

    @Override
    @NonNull
    public Locale resolveLocale(HttpServletRequest request) {

        String language = request.getHeader("Accept-Language");

        if (StringUtils.isBlank(language)) {
            return DEFAULT_LOCALE;
        }

        try {
            Locale locale = Locale.lookup(Locale.LanguageRange.parse(language), SUPPORTED_LANGUAGES);
            return Locale.ENGLISH.equals(locale) ? Locale.US : DEFAULT_LOCALE;
        } catch (IllegalArgumentException e) {
            return DEFAULT_LOCALE;
        }
    }

    @Override
    public void setLocale(
            @NonNull HttpServletRequest request,
            HttpServletResponse response,
            Locale locale
    ) {

        throw new UnsupportedOperationException("Cannot change locale - use Accept-Language header");
    }

}
