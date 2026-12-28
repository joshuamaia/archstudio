package br.com.archstudio.catalog.domain.model;

import br.com.archstudio.shared.domain.model.ComponentCategory;

import java.util.List;
import java.util.Map;

/** A component type offered by the catalogue, either built in or created by the user. */
public record ComponentTemplate(String type, ComponentCategory category, String name, String icon, String descriptionEn,
                                String descriptionPt, Map<String, Object> defaultProperties, List<String> propertyKeys,
                                boolean custom, int position, long revision) {

    public static final String CUSTOM_PREFIX = "CUSTOM_";
}
