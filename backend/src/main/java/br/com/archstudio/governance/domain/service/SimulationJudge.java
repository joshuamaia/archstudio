package br.com.archstudio.governance.domain.service;

import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.governance.domain.model.DecisionEvidence.Outcome;
import br.com.archstudio.governance.domain.model.Evidence;
import br.com.archstudio.governance.domain.model.Hit;
import br.com.archstudio.resilience.domain.model.BlastRadius;
import br.com.archstudio.simulation.domain.model.ImpactLevel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/** Compares what a decision promises during a failure with what a simulation showed. */
public final class SimulationJudge {

    /** @param hit always present; it only becomes an alert when the outcome is a violation */
    public record Verdict(Outcome outcome, Hit hit) {
    }

    private SimulationJudge() {
    }

    /** Empty when the simulated failure says nothing about the trigger. */
    public static Optional<Verdict> judge(ReviewTrigger t, BlastRadius impact, UUID simulationId, String simulationName,
                                          Integer versionNumber) {
        if (t.type() != ReviewTrigger.Type.SIMULATION) {
            return Optional.empty();
        }
        boolean related = t.conditionId() == null
                ? !impact.originIds().contains(t.targetId()) && !(impact.originIds().isEmpty() && impact.originConnections().isEmpty())
                : impact.originIds().contains(t.conditionId());
        if (!related) {
            return Optional.empty();
        }
        ImpactLevel accepted = ImpactLevel.valueOf(t.value());
        ImpactLevel observed = impact.levels().get(t.targetId());
        Outcome outcome = observed == null || observed == ImpactLevel.UNDETERMINED ? Outcome.INCONCLUSIVE
                : observed.worseThan(accepted) ? Outcome.VIOLATED : Outcome.CONFIRMED;
        List<UUID> components = Stream.concat(Stream.of(t.targetId()), t.conditionId() == null ? impact.originIds().stream()
                : Stream.of(t.conditionId())).distinct().toList();
        Map<UUID, String> names = new LinkedHashMap<>();
        components.stream().filter(impact.names()::containsKey).forEach(id -> names.put(id, impact.names().get(id)));
        return Optional.of(new Verdict(outcome, new Hit(t.id(), t.type(), t.severity(), TriggerEvaluator.classification(t),
                t.id() + ":simulation", new Evidence("≤ " + accepted, observed == null ? "" : observed.name(), components,
                List.of(), names, simulationId, simulationName, versionNumber))));
    }
}
