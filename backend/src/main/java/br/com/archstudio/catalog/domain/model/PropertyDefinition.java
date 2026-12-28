package br.com.archstudio.catalog.domain.model;

import java.util.List;

/** Describes how a dynamic property is edited and validated. Labels are translated by the user interface. */
public record PropertyDefinition(String key, String group, Kind kind, String unit, Double min, Double max,
                                 List<String> options) {
    public enum Kind { NUMBER, INTEGER, BOOLEAN, TEXT, SELECT }
}
