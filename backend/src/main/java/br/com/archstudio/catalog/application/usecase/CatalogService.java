package br.com.archstudio.catalog.application.usecase;

import br.com.archstudio.catalog.application.port.in.BrowseCatalog;
import br.com.archstudio.catalog.application.port.out.BuiltInLibrary;
import br.com.archstudio.catalog.application.port.out.CatalogRepository;
import br.com.archstudio.catalog.domain.model.ArchitectureTemplate;
import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.catalog.domain.model.PropertyDefinition;
import br.com.archstudio.shared.domain.exception.DomainException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class CatalogService implements BrowseCatalog {

    private static final int MAX_CUSTOM = 200;

    private final CatalogRepository repository;
    private final BuiltInLibrary library;
    private final Clock clock;

    CatalogService(CatalogRepository repository, BuiltInLibrary library, Clock clock) {
        this.repository = repository;
        this.library = library;
        this.clock = clock;
    }

    /** Aligns the database with the content shipped in this release. Idempotent. */
    public void synchronise() {
        library.components().forEach(c -> repository.save(c, clock.instant()));
        library.templates().forEach(t -> repository.save(t, clock.instant()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ComponentTemplate> components() {
        return repository.components();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, ComponentTemplate> componentsByType() {
        return components().stream().collect(Collectors.toMap(ComponentTemplate::type, Function.identity()));
    }

    @Override
    public List<PropertyDefinition> properties() {
        return library.properties();
    }

    @Override
    public ComponentTemplate createCustom(CustomComponent c) {
        String type = ComponentTemplate.CUSTOM_PREFIX + slug(c.name());
        List<ComponentTemplate> all = repository.components();
        if (all.stream().anyMatch(t -> t.type().equals(type))) {
            throw DomainException.conflict("component-type-exists", "A custom component with this name already exists");
        }
        if (all.stream().filter(ComponentTemplate::custom).count() >= MAX_CUSTOM) {
            throw DomainException.limit("too-many-custom-components", "Custom component limit reached");
        }
        return repository.save(build(type, c, 1000 + all.size()), clock.instant());
    }

    @Override
    public ComponentTemplate updateCustom(String type, CustomComponent c) {
        return repository.save(build(type, c, custom(type).position()), clock.instant());
    }

    @Override
    public void deleteCustom(String type) {
        custom(type);
        if (repository.isInUse(type)) {
            throw DomainException.conflict("component-type-in-use", "The component type is used by at least one architecture");
        }
        repository.deleteComponent(type);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ArchitectureTemplate> templates() {
        return repository.templates();
    }

    @Override
    @Transactional(readOnly = true)
    public ArchitectureTemplate template(String id) {
        return repository.template(id).orElseThrow(() -> DomainException.notFound("Template", id));
    }

    private ComponentTemplate custom(String type) {
        ComponentTemplate existing = repository.component(type)
                .orElseThrow(() -> DomainException.notFound("Component type", type));
        if (!existing.custom()) {
            throw DomainException.conflict("built-in-component", "Built-in components cannot be changed");
        }
        return existing;
    }

    private ComponentTemplate build(String type, CustomComponent c, int position) {
        List<String> keys = library.properties().stream().map(PropertyDefinition::key).toList();
        String description = c.description() == null ? "" : c.description();
        return new ComponentTemplate(type, c.category(), c.name().strip(), c.icon(), description, description,
                c.defaultProperties() == null ? Map.of() : c.defaultProperties(), keys, true, position, c.revision());
    }

    private static String slug(String name) {
        String slug = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
        if (slug.isEmpty()) {
            throw DomainException.invalid("component-name-invalid", "The name must contain letters or digits");
        }
        return slug.substring(0, Math.min(slug.length(), 50));
    }
}
