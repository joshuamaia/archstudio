package br.com.archstudio.resilience.infrastructure.adapter.in.web;

import br.com.archstudio.resilience.application.port.in.StudyResilience;
import br.com.archstudio.resilience.application.port.in.StudyResilience.CompareScenario;
import br.com.archstudio.resilience.application.port.in.StudyResilience.ImpactComparison;
import br.com.archstudio.resilience.application.port.in.StudyResilience.Overview;
import br.com.archstudio.resilience.application.port.in.StudyResilience.Variant;
import br.com.archstudio.resilience.domain.model.BlastRadius;
import br.com.archstudio.resilience.domain.model.ResiliencePattern;
import br.com.archstudio.resilience.domain.model.ResiliencePolicy;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Resilience studio")
class ResilienceController {

    record PatternView(ResiliencePattern pattern, ResiliencePattern.Scope scope, Map<String, Object> defaults) {
    }

    record PoliciesRequest(@NotNull @Size(max = 500) List<@NotNull ResiliencePolicy> policies, long revision) {
    }

    record PoliciesResponse(long revision) {
    }

    record CompareRequest(@NotBlank @Size(max = 120) String name, @NotNull SimulationConfig config, @NotNull Variant left,
                          @NotNull Variant right) {
    }

    private final StudyResilience resilience;

    ResilienceController(StudyResilience resilience) {
        this.resilience = resilience;
    }

    @GetMapping("/resilience-patterns")
    List<PatternView> patterns() {
        return Arrays.stream(ResiliencePattern.values()).map(p -> new PatternView(p, p.scope(), p.defaults())).toList();
    }

    /** Dependency analysis, indicators and mechanisms in use. Omit {@code versionId} for the working copy. */
    @GetMapping("/projects/{projectId}/resilience")
    Overview overview(@PathVariable UUID projectId, @RequestParam(required = false) UUID versionId) {
        return resilience.overview(projectId, versionId);
    }

    /** Writes mechanisms into the working copy. {@code revision} is the one of the architecture. */
    @PutMapping("/projects/{projectId}/resilience/policies")
    PoliciesResponse configure(@PathVariable UUID projectId, @Valid @RequestBody PoliciesRequest request) {
        return new PoliciesResponse(resilience.configure(projectId, request.policies(), request.revision()));
    }

    /** Blast radius of a simulation that was already run. */
    @GetMapping("/projects/{projectId}/resilience/impact/{executionId}")
    BlastRadius impact(@PathVariable UUID projectId, @PathVariable UUID executionId) {
        return resilience.impact(projectId, executionId);
    }

    @GetMapping(value = "/projects/{projectId}/resilience/impact/{executionId}/markdown", produces = "text/markdown;charset=UTF-8")
    String impactReport(@PathVariable UUID projectId, @PathVariable UUID executionId) {
        return resilience.impactReport(projectId, executionId);
    }

    /** Runs the same failure on two variants and stores both results. */
    @PostMapping("/projects/{projectId}/resilience/comparisons")
    @ResponseStatus(HttpStatus.CREATED)
    ImpactComparison compare(@PathVariable UUID projectId, @Valid @RequestBody CompareRequest r) {
        return resilience.compare(projectId, new CompareScenario(r.name(), r.config(), r.left(), r.right()));
    }

    @GetMapping("/projects/{projectId}/resilience/comparisons")
    List<ImpactComparison> comparisons(@PathVariable UUID projectId) {
        return resilience.comparisons(projectId);
    }

    @GetMapping("/projects/{projectId}/resilience/comparisons/{id}")
    ImpactComparison comparison(@PathVariable UUID projectId, @PathVariable UUID id) {
        return resilience.comparison(projectId, id);
    }

    @GetMapping(value = "/projects/{projectId}/resilience/comparisons/{id}/markdown", produces = "text/markdown;charset=UTF-8")
    String comparisonReport(@PathVariable UUID projectId, @PathVariable UUID id) {
        return resilience.comparisonReport(projectId, id);
    }

    @DeleteMapping("/projects/{projectId}/resilience/comparisons/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID projectId, @PathVariable UUID id) {
        resilience.deleteComparison(projectId, id);
    }
}
