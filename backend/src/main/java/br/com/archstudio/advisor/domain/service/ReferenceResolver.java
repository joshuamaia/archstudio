package br.com.archstudio.advisor.domain.service;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Replaces [C1] codes by component names and exposes the ones that do not exist in the model. */
public final class ReferenceResolver {

    private static final Pattern CODE = Pattern.compile("\\[(C\\d{1,4})]");

    private ReferenceResolver() {
    }

    /** @param invalid codes invented by the model */
    public record Resolved(String text, Set<String> referenced, Set<String> invalid) {
    }

    public static Resolved resolve(String answer, Map<String, String> references) {
        Set<String> referenced = new TreeSet<>();
        Set<String> invalid = new TreeSet<>();
        String text = CODE.matcher(answer).replaceAll(m -> {
            String name = references.get(m.group(1));
            if (name == null) {
                invalid.add(m.group(1));
                return Matcher.quoteReplacement("[?" + m.group(1) + "]");
            }
            referenced.add(name);
            return Matcher.quoteReplacement("**" + name.replace("*", "") + "**");
        });
        return new Resolved(text, referenced, invalid);
    }
}
