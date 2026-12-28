package br.com.archstudio.shared.application.port;

import java.util.Map;

/** Localized texts for content produced by the back-end (rule catalogue, reports, exported documents). */
public interface Localization {

    enum Language { EN, PT }

    Language language();

    /** Resolves {@code key} in the current language, replacing <code>{name}</code> placeholders. */
    String text(String key, Map<String, ?> arguments);

    default String text(String key) {
        return text(key, Map.of());
    }
}
