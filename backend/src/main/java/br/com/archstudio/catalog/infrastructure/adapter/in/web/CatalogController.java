package br.com.archstudio.catalog.infrastructure.adapter.in.web;

import br.com.archstudio.catalog.application.port.in.BrowseCatalog;
import br.com.archstudio.catalog.application.port.in.BrowseCatalog.CustomComponent;
import br.com.archstudio.catalog.domain.model.ArchitectureTemplate;
import br.com.archstudio.catalog.domain.model.ArchitectureTemplate.Guide;
import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.catalog.domain.model.PropertyDefinition;
import br.com.archstudio.shared.application.port.Localization;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentCategory;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Catalog and templates")
class CatalogController {

    record ComponentTypeResponse(String type, ComponentCategory category, String name, String icon, String description,
                                 Map<String, Object> defaultProperties, List<String> propertyKeys, boolean custom,
                                 long revision) {
    }

    record CatalogResponse(List<ComponentTypeResponse> components, List<PropertyDefinition> properties) {
    }

    record CustomComponentRequest(@NotBlank @Size(max = 80) String name, @NotNull ComponentCategory category,
                                  @NotBlank @Size(max = 40) @Pattern(regexp = "[a-z0-9-]+") String icon,
                                  @Size(max = 400) String description,
                                  @Size(max = 60) Map<String, Object> defaultProperties, long revision) {
        CustomComponent toCommand() {
            return new CustomComponent(name, category, icon, description, defaultProperties, revision);
        }
    }

    record TemplateSummary(String id, boolean antipattern, String name, String description, int componentCount,
                           int connectionCount) {
    }

    record TemplateResponse(String id, boolean antipattern, Guide guide, ArchitectureModel model) {
    }

    private final BrowseCatalog catalog;
    private final Localization localization;

    CatalogController(BrowseCatalog catalog, Localization localization) {
        this.catalog = catalog;
        this.localization = localization;
    }

    @GetMapping("/component-catalog")
    CatalogResponse components() {
        return new CatalogResponse(catalog.components().stream().map(this::toResponse).toList(), catalog.properties());
    }

    @PostMapping("/component-catalog")
    @ResponseStatus(HttpStatus.CREATED)
    ComponentTypeResponse create(@Valid @RequestBody CustomComponentRequest request) {
        return toResponse(catalog.createCustom(request.toCommand()));
    }

    @PutMapping("/component-catalog/{type}")
    ComponentTypeResponse update(@PathVariable String type, @Valid @RequestBody CustomComponentRequest request) {
        return toResponse(catalog.updateCustom(type, request.toCommand()));
    }

    @DeleteMapping("/component-catalog/{type}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String type) {
        catalog.deleteCustom(type);
    }

    @GetMapping("/templates")
    List<TemplateSummary> templates() {
        return catalog.templates().stream().map(t -> new TemplateSummary(t.id(), t.antipattern(), guide(t).name(),
                guide(t).description(), t.model().components().size(), t.model().connections().size())).toList();
    }

    @GetMapping("/templates/{id}")
    TemplateResponse template(@PathVariable String id) {
        ArchitectureTemplate t = catalog.template(id);
        return new TemplateResponse(t.id(), t.antipattern(), guide(t), t.model());
    }

    private Guide guide(ArchitectureTemplate t) {
        return t.guides().get(localization.language().name().toLowerCase());
    }

    private ComponentTypeResponse toResponse(ComponentTemplate t) {
        String description = localization.language() == Localization.Language.PT ? t.descriptionPt() : t.descriptionEn();
        return new ComponentTypeResponse(t.type(), t.category(), t.name(), t.icon(), description, t.defaultProperties(),
                t.propertyKeys(), t.custom(), t.revision());
    }
}
