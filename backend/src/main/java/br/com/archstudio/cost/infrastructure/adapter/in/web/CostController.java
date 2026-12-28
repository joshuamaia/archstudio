package br.com.archstudio.cost.infrastructure.adapter.in.web;

import br.com.archstudio.cost.application.port.in.EstimateCosts;
import br.com.archstudio.cost.application.port.in.EstimateCosts.CostComparison;
import br.com.archstudio.cost.application.port.in.EstimateCosts.CostEstimate;
import br.com.archstudio.cost.domain.model.CostParameters;
import br.com.archstudio.cost.domain.model.CostResult;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Cost estimates")
class CostController {

    record PreviewRequest(UUID versionId, @NotNull CostParameters parameters) {
    }

    record EstimateRequest(@NotBlank @Size(max = 120) String name, UUID versionId, @NotNull CostParameters parameters) {
    }

    private final EstimateCosts costs;

    CostController(EstimateCosts costs) {
        this.costs = costs;
    }

    @PostMapping("/projects/{projectId}/cost-estimates/preview")
    CostResult preview(@PathVariable UUID projectId, @Valid @RequestBody PreviewRequest request) {
        return costs.preview(projectId, request.versionId(), request.parameters());
    }

    @PostMapping("/projects/{projectId}/cost-estimates")
    @ResponseStatus(HttpStatus.CREATED)
    CostEstimate save(@PathVariable UUID projectId, @Valid @RequestBody EstimateRequest request) {
        return costs.save(projectId, request.versionId(), request.name(), request.parameters());
    }

    @GetMapping("/projects/{projectId}/cost-estimates")
    List<CostEstimate> list(@PathVariable UUID projectId) {
        return costs.list(projectId);
    }

    @DeleteMapping("/projects/{projectId}/cost-estimates/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID projectId, @PathVariable UUID id) {
        costs.delete(projectId, id);
    }

    @GetMapping("/cost-estimates/compare")
    CostComparison compare(@RequestParam UUID left, @RequestParam UUID right) {
        return costs.compare(left, right);
    }
}
