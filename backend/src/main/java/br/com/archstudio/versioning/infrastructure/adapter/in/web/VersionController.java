package br.com.archstudio.versioning.infrastructure.adapter.in.web;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.versioning.application.port.in.ManageVersions;
import br.com.archstudio.versioning.application.port.in.ManageVersions.Comparison;
import br.com.archstudio.versioning.domain.model.ArchitectureVersion;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/versions")
@Tag(name = "Versions")
class VersionController {

    record PublishRequest(@NotBlank @Size(max = 120) String name, @Size(max = 4000) String description) {
    }

    record RestoreRequest(@Size(max = 4000) String description) {
    }

    record DuplicateRequest(@NotBlank @Size(max = 120) String projectName) {
    }

    record DuplicateResponse(UUID projectId) {
    }

    record VersionDetails(ArchitectureVersion version, ArchitectureModel model) {
    }

    private final ManageVersions versions;

    VersionController(ManageVersions versions) {
        this.versions = versions;
    }

    @GetMapping
    List<ArchitectureVersion> history(@PathVariable UUID projectId) {
        return versions.history(projectId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ArchitectureVersion publish(@PathVariable UUID projectId, @Valid @RequestBody PublishRequest request) {
        return versions.publish(projectId, request.name(), request.description());
    }

    @GetMapping("/{id}")
    VersionDetails get(@PathVariable UUID projectId, @PathVariable UUID id) {
        return new VersionDetails(versions.get(projectId, id), versions.model(projectId, id));
    }

    @PostMapping("/{id}/restore")
    @ResponseStatus(HttpStatus.CREATED)
    ArchitectureVersion restore(@PathVariable UUID projectId, @PathVariable UUID id, @Valid @RequestBody RestoreRequest request) {
        return versions.restore(projectId, id, request.description());
    }

    @PostMapping("/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    DuplicateResponse duplicate(@PathVariable UUID projectId, @PathVariable UUID id,
                                @Valid @RequestBody DuplicateRequest request) {
        return new DuplicateResponse(versions.duplicate(projectId, id, request.projectName()));
    }

    /** Omit {@code to} (or {@code from}) to use the working copy. */
    @GetMapping("/compare")
    Comparison compare(@PathVariable UUID projectId, @RequestParam(required = false) UUID from,
                       @RequestParam(required = false) UUID to) {
        return versions.compare(projectId, from, to);
    }
}
