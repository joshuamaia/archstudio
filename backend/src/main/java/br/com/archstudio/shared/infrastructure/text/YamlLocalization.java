package br.com.archstudio.shared.infrastructure.text;

import br.com.archstudio.shared.application.port.Localization;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/** Loads {@code texts/en.yaml} and {@code texts/pt.yaml}; the language follows the request's Accept-Language. */
@Component
public class YamlLocalization implements Localization {

    private final Map<Language, Map<String, String>> texts = new EnumMap<>(Language.class);

    public YamlLocalization() {
        for (Language language : Language.values()) {
            Map<String, String> flat = new HashMap<>();
            for (String file : new String[]{"rules", "messages"}) {
                flatten("", read("texts/%s_%s.yaml".formatted(file, language.name().toLowerCase())), flat);
            }
            texts.put(language, flat);
        }
    }

    @Override
    public Language language() {
        return "pt".equals(LocaleContextHolder.getLocale().getLanguage()) ? Language.PT : Language.EN;
    }

    @Override
    public String text(String key, Map<String, ?> arguments) {
        String template = texts.get(language()).getOrDefault(key, key);
        for (Map.Entry<String, ?> argument : arguments.entrySet()) {
            template = template.replace("{" + argument.getKey() + "}", String.valueOf(argument.getValue()));
        }
        return template;
    }

    public Map<String, String> all(Language language) {
        return Map.copyOf(texts.get(language));
    }

    private static Map<?, ?> read(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void flatten(String prefix, Map<?, ?> source, Map<String, String> target) {
        source.forEach((k, v) -> {
            if (v instanceof Map<?, ?> nested) {
                flatten(prefix + k + ".", nested, target);
            } else {
                target.put(prefix + k, String.valueOf(v).strip());
            }
        });
    }
}
