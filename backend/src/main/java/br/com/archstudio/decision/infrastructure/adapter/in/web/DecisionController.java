package br.com.archstudio.decision.infrastructure.adapter.in.web;

import br.com.archstudio.decision.application.port.in.ManageDecisions;
import br.com.archstudio.decision.application.port.in.ManageDecisions.Revision;
import br.com.archstudio.decision.application.port.in.ManageDecisions.SaveDecision;
import br.com.archstudio.decision.domain.model.DecisionGovernance;
import br.com.archstudio.decision.domain.model.DecisionLink;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionRecord.Alternative;
import br.com.archstudio.decision.domain.model.DecisionRecord.Content;
import br.com.archstudio.decision.domain.model.DecisionRecord.Edition;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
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

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/decisions")
@Tag(name = "Architecture Decision Records")
class DecisionController {

    record AlternativeRequest(@NotBlank @Size(max = 160) String name, @Size(max = 4000) String description) {
    }

    record DecisionRequest(@NotBlank @Size(max = 160) String title, @NotNull DecisionStatus status,
                           @Size(max = 20000) String context, @Size(max = 20000) String problem,
                           @Size(max = 20000) String requirements,
                           @Size(max = 20) List<@Valid AlternativeRequest> alternatives,
                           @Size(max = 20000) String decision, @Size(max = 20000) String justification,
                           @Size(max = 30) List<@NotBlank @Size(max = 1000) String> positiveConsequences,
                           @Size(max = 30) List<@NotBlank @Size(max = 1000) String> negativeConsequences,
                           @Size(max = 20000) String tradeOffs, @Size(max = 300) List<UUID> componentIds,
                           @Size(max = 100) List<UUID> relatedIds, UUID versionId, boolean aiSuggested, long revision,
                           @Size(max = 30) List<@NotBlank @Size(max = 1000) String> assumptions,
                           @Size(max = 30) List<@NotBlank @Size(max = 1000) String> constraints,
                           @Size(max = 30) List<@NotBlank @Size(max = 1000) String> evidence,
                           @Size(max = 30) List<@NotBlank @Size(max = 1000) String> validationCriteria,
                           @Size(max = 20) List<@NotBlank @Size(max = 120) String> owners, LocalDate decidedOn,
                           LocalDate lastReviewedOn, @Size(max = 50) List<@NotNull DecisionLink> links,
                           @Size(max = 50) List<@NotNull ReviewTrigger> triggers, @Size(max = 2000) String changeReason) {
        SaveDecision toCommand() {
            List<Alternative> options = alternatives == null ? List.of() : alternatives.stream()
                    .map(a -> new Alternative(a.name(), a.description() == null ? "" : a.description())).toList();
            Content content = new Content(context, problem, requirements, options, decision, justification,
                    positiveConsequences, negativeConsequences, tradeOffs, assumptions, constraints, evidence, validationCriteria);
            return new SaveDecision(new Edition(title, status, content, componentIds, relatedIds, versionId,
                    new DecisionGovernance(owners, decidedOn, lastReviewedOn, links, triggers, null, null)), changeReason, revision);
        }
    }

    record SupersedeRequest(@NotNull UUID replacementId, @Size(max = 2000) String reason) {
    }

    private final ManageDecisions decisions;

    DecisionController(ManageDecisions decisions) {
        this.decisions = decisions;
    }

    @GetMapping
    List<DecisionRecord> search(@PathVariable UUID projectId, @RequestParam(required = false) @Size(max = 120) String q,
                                @RequestParam(required = false) DecisionStatus status) {
        return decisions.search(projectId, q, status);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    DecisionRecord create(@PathVariable UUID projectId, @Valid @RequestBody DecisionRequest request) {
        return decisions.create(projectId, request.toCommand(), request.aiSuggested());
    }

    @GetMapping("/{id}")
    DecisionRecord get(@PathVariable UUID projectId, @PathVariable UUID id) {
        return decisions.get(projectId, id);
    }

    @PutMapping("/{id}")
    DecisionRecord update(@PathVariable UUID projectId, @PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return decisions.update(projectId, id, request.toCommand());
    }

    /** The old decision becomes superseded and both point at each other. */
    @PostMapping("/{id}/supersede")
    DecisionRecord supersede(@PathVariable UUID projectId, @PathVariable UUID id, @Valid @RequestBody SupersedeRequest request) {
        return decisions.supersede(projectId, id, request.replacementId(), request.reason());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID projectId, @PathVariable UUID id) {
        decisions.delete(projectId, id);
    }

    @GetMapping("/{id}/history")
    List<Revision> history(@PathVariable UUID projectId, @PathVariable UUID id) {
        return decisions.history(projectId, id);
    }

    @GetMapping(value = "/{id}/markdown", produces = "text/markdown;charset=UTF-8")
    String markdown(@PathVariable UUID projectId, @PathVariable UUID id) {
        return decisions.markdown(projectId, id);
    }
}
