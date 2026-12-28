package br.com.archstudio.capacity.infrastructure.adapter.in.web;

import br.com.archstudio.capacity.application.port.in.PlanCapacity;
import br.com.archstudio.capacity.application.port.in.PlanCapacity.CapacityPlan;
import br.com.archstudio.capacity.domain.model.CapacityParameters;
import br.com.archstudio.capacity.domain.model.CapacityResult;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/capacity-plans")
@Tag(name = "Capacity planning")
class CapacityController {

    record PreviewRequest(UUID versionId, @NotNull CapacityParameters parameters) {
    }

    record PlanRequest(@NotBlank @Size(max = 120) String name, UUID versionId, @NotNull CapacityParameters parameters) {
    }

    private final PlanCapacity capacity;

    CapacityController(PlanCapacity capacity) {
        this.capacity = capacity;
    }

    @PostMapping("/preview")
    CapacityResult preview(@PathVariable UUID projectId, @Valid @RequestBody PreviewRequest request) {
        return capacity.preview(projectId, request.versionId(), request.parameters());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CapacityPlan save(@PathVariable UUID projectId, @Valid @RequestBody PlanRequest request) {
        return capacity.save(projectId, request.versionId(), request.name(), request.parameters());
    }

    @GetMapping
    List<CapacityPlan> list(@PathVariable UUID projectId) {
        return capacity.list(projectId);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID projectId, @PathVariable UUID id) {
        capacity.delete(projectId, id);
    }
}
