package br.com.archstudio.catalog.application.port.out;

import br.com.archstudio.catalog.domain.model.ArchitectureTemplate;
import br.com.archstudio.catalog.domain.model.ComponentTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CatalogRepository {

    List<ComponentTemplate> components();

    Optional<ComponentTemplate> component(String type);

    ComponentTemplate save(ComponentTemplate template, Instant now);

    void deleteComponent(String type);

    boolean isInUse(String type);

    List<ArchitectureTemplate> templates();

    Optional<ArchitectureTemplate> template(String id);

    void save(ArchitectureTemplate template, Instant now);
}
