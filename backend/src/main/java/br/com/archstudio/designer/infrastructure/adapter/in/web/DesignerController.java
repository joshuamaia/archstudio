package br.com.archstudio.designer.infrastructure.adapter.in.web;

import br.com.archstudio.designer.application.port.in.DesignArchitecture;
import br.com.archstudio.designer.domain.model.Workspace;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentCategory;
import br.com.archstudio.shared.domain.model.ComponentGroup;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Protocol;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
@Tag(name = "Designer")
class DesignerController {

    record ComponentRequest(UUID id, @NotBlank @Size(max = 60) String type, @NotBlank @Size(max = 120) String name,
                            @Size(max = 4000) String description, double x, double y, UUID groupId,
                            Map<String, Object> properties) {
        ComponentNode toDomain(UUID identity) {
            // The category is resolved from the catalogue by the use case.
            return new ComponentNode(identity, type, ComponentCategory.CUSTOM, name, description, x, y, groupId, properties);
        }
    }

    record ConnectionRequest(UUID id, @NotNull UUID sourceId, @NotNull UUID targetId, @NotNull Protocol protocol,
                             Boolean async, @Size(max = 120) String label, Map<String, Object> properties) {
        ConnectionEdge toDomain(UUID identity) {
            return new ConnectionEdge(identity, sourceId, targetId, protocol,
                    async == null ? protocol.asyncByNature() : async, label, properties);
        }
    }

    record ArchitectureRequest(long revision, @NotNull List<@Valid ComponentRequest> components,
                               @NotNull List<@Valid ConnectionRequest> connections, List<ComponentGroup> groups) {
        ArchitectureModel toDomain() {
            return new ArchitectureModel(components.stream().map(c -> c.toDomain(c.id())).toList(),
                    connections.stream().map(c -> c.toDomain(c.id())).toList(), groups);
        }
    }

    record ArchitectureResponse(UUID projectId, long revision, Instant updatedAt, List<ComponentNode> components,
                                List<ConnectionEdge> connections, List<ComponentGroup> groups) {
        static ArchitectureResponse of(Workspace w) {
            return new ArchitectureResponse(w.projectId(), w.revision(), w.updatedAt(), w.model().components(),
                    w.model().connections(), w.model().groups());
        }
    }

    record SavedResponse(long revision, Instant updatedAt) {
    }

    private final DesignArchitecture designer;

    DesignerController(DesignArchitecture designer) {
        this.designer = designer;
    }

    @GetMapping("/architecture")
    ArchitectureResponse load(@PathVariable UUID projectId) {
        return ArchitectureResponse.of(designer.load(projectId));
    }

    @PutMapping("/architecture")
    SavedResponse save(@PathVariable UUID projectId, @Valid @RequestBody ArchitectureRequest request) {
        Workspace saved = designer.save(projectId, request.toDomain(), request.revision());
        return new SavedResponse(saved.revision(), saved.updatedAt());
    }

    @GetMapping("/components")
    List<ComponentNode> components(@PathVariable UUID projectId) {
        return designer.load(projectId).model().components();
    }

    @PostMapping("/components")
    @ResponseStatus(HttpStatus.CREATED)
    ComponentNode addComponent(@PathVariable UUID projectId, @Valid @RequestBody ComponentRequest request) {
        return designer.putComponent(projectId, request.toDomain(UUID.randomUUID()));
    }

    @PutMapping("/components/{id}")
    ComponentNode putComponent(@PathVariable UUID projectId, @PathVariable UUID id,
                               @Valid @RequestBody ComponentRequest request) {
        return designer.putComponent(projectId, request.toDomain(id));
    }

    @DeleteMapping("/components/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeComponent(@PathVariable UUID projectId, @PathVariable UUID id) {
        designer.removeComponent(projectId, id);
    }

    @GetMapping("/connections")
    List<ConnectionEdge> connections(@PathVariable UUID projectId) {
        return designer.load(projectId).model().connections();
    }

    @PostMapping("/connections")
    @ResponseStatus(HttpStatus.CREATED)
    ConnectionEdge addConnection(@PathVariable UUID projectId, @Valid @RequestBody ConnectionRequest request) {
        return designer.putConnection(projectId, request.toDomain(UUID.randomUUID()));
    }

    @PutMapping("/connections/{id}")
    ConnectionEdge putConnection(@PathVariable UUID projectId, @PathVariable UUID id,
                                 @Valid @RequestBody ConnectionRequest request) {
        return designer.putConnection(projectId, request.toDomain(id));
    }

    @DeleteMapping("/connections/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeConnection(@PathVariable UUID projectId, @PathVariable UUID id) {
        designer.removeConnection(projectId, id);
    }
}
