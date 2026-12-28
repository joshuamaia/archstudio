package br.com.archstudio.catalog.application.port.in;

import br.com.archstudio.catalog.domain.model.ArchitectureTemplate;
import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.catalog.domain.model.PropertyDefinition;
import br.com.archstudio.shared.domain.model.ComponentCategory;

import java.util.List;
import java.util.Map;

public interface BrowseCatalog {

    List<ComponentTemplate> components();

    /** Types indexed by identifier, for validation. */
    Map<String, ComponentTemplate> componentsByType();

    List<PropertyDefinition> properties();

    ComponentTemplate createCustom(CustomComponent command);

    ComponentTemplate updateCustom(String type, CustomComponent command);

    void deleteCustom(String type);

    List<ArchitectureTemplate> templates();

    ArchitectureTemplate template(String id);

    record CustomComponent(String name, ComponentCategory category, String icon, String description,
                           Map<String, Object> defaultProperties, long revision) {
    }
}
