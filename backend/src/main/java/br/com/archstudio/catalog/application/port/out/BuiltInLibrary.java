package br.com.archstudio.catalog.application.port.out;

import br.com.archstudio.catalog.domain.model.ArchitectureTemplate;
import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.catalog.domain.model.PropertyDefinition;

import java.util.List;

/** Content shipped with the application. */
public interface BuiltInLibrary {

    List<ComponentTemplate> components();

    List<PropertyDefinition> properties();

    List<ArchitectureTemplate> templates();
}
