package br.com.archstudio.shared.domain.model;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Properties that hold several names separated by commas: zones, regions, business flows. */
public final class Placement {

    private Placement() {
    }

    /** Distinct names, as they were typed. */
    public static List<String> names(ComponentNode c, String property) {
        return c.text(property).stream().flatMap(t -> Arrays.stream(t.split(","))).map(String::strip)
                .filter(t -> !t.isEmpty()).distinct().toList();
    }

    /** Names prepared for comparison: "Zone A" and "zone a" are the same place. */
    public static List<String> keys(ComponentNode c, String property) {
        return names(c, property).stream().map(Placement::key).distinct().toList();
    }

    public static String key(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }
}
