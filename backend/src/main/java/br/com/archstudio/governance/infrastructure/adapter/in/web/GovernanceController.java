package br.com.archstudio.governance.infrastructure.adapter.in.web;

import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.governance.application.port.in.GovernDecisions;
import br.com.archstudio.governance.application.port.in.GovernDecisions.Matrix;
import br.com.archstudio.governance.application.port.in.GovernDecisions.Panel;
import br.com.archstudio.governance.domain.model.DecisionEvidence;
import br.com.archstudio.governance.domain.model.DriftReport;
import br.com.archstudio.governance.domain.model.GovernanceEvent;
import br.com.archstudio.governance.domain.model.GovernanceMetrics;
import br.com.archstudio.governance.domain.model.ReviewAlert;
import br.com.archstudio.governance.domain.model.ReviewAlert.Resolution;
import br.com.archstudio.governance.domain.model.ReviewAlert.Source;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
@Tag(name = "Decision governance")
class GovernanceController {

    record NoteRequest(@Size(max = 1900) String note) {
    }

    record CloseRequest(@NotNull Resolution resolution, @Size(max = 1900) String note) {
    }

    /** {@code versionId} is the new reference version; omit it to take the latest published one. */
    record ReviewRequest(@NotNull Resolution resolution, UUID versionId, @Size(max = 1900) String note) {
    }

    private final GovernDecisions governance;

    GovernanceController(GovernDecisions governance) {
        this.governance = governance;
    }

    @GetMapping("/governance")
    Panel panel(@PathVariable UUID projectId) {
        return governance.panel(projectId);
    }

    /** Evaluates now. The same evaluation runs by itself after every save and publication. */
    @PostMapping("/governance/evaluations")
    GovernanceMetrics evaluate(@PathVariable UUID projectId) {
        return governance.evaluate(projectId, Source.MANUAL);
    }

    @GetMapping("/governance/drift")
    DriftReport drift(@PathVariable UUID projectId, @RequestParam(required = false) UUID versionId) {
        return governance.drift(projectId, versionId);
    }

    @GetMapping("/governance/matrix")
    Matrix matrix(@PathVariable UUID projectId) {
        return governance.matrix(projectId);
    }

    @GetMapping("/governance/alerts")
    List<ReviewAlert> alerts(@PathVariable UUID projectId, @RequestParam(required = false) UUID decisionId,
                             @RequestParam(defaultValue = "false") boolean onlyOpen) {
        return governance.alerts(projectId, decisionId, onlyOpen);
    }

    @PostMapping("/governance/alerts/{id}/acknowledge")
    ReviewAlert acknowledge(@PathVariable UUID projectId, @PathVariable UUID id) {
        return governance.acknowledge(projectId, id);
    }

    @PostMapping("/governance/alerts/{id}/close")
    ReviewAlert close(@PathVariable UUID projectId, @PathVariable UUID id, @Valid @RequestBody CloseRequest request) {
        return governance.close(projectId, id, request.resolution(), request.note());
    }

    @GetMapping("/governance/events")
    List<GovernanceEvent> events(@PathVariable UUID projectId, @RequestParam(required = false) UUID decisionId,
                                 @RequestParam(defaultValue = "50") int limit) {
        return governance.events(projectId, decisionId, Math.clamp(limit, 1, 200));
    }

    @PostMapping("/decisions/{id}/review/start")
    DecisionRecord startReview(@PathVariable UUID projectId, @PathVariable UUID id, @Valid @RequestBody NoteRequest request) {
        return governance.startReview(projectId, id, request.note());
    }

    @PostMapping("/decisions/{id}/review/complete")
    DecisionRecord completeReview(@PathVariable UUID projectId, @PathVariable UUID id, @Valid @RequestBody ReviewRequest request) {
        return governance.completeReview(projectId, id, request.resolution(), request.versionId(), request.note());
    }

    @GetMapping("/decisions/{id}/evidence")
    List<DecisionEvidence> evidence(@PathVariable UUID projectId, @PathVariable UUID id) {
        return governance.evidence(projectId, id);
    }
}
