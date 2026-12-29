package br.com.archstudio.governance.domain.service;

import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.decision.domain.model.ReviewState;
import br.com.archstudio.governance.domain.model.GovernanceMetrics;
import br.com.archstudio.governance.domain.model.ReviewAlert;
import br.com.archstudio.governance.domain.model.ReviewAlert.Classification;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.Traits;
import br.com.archstudio.versioning.domain.model.ModelDiff;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Formulas of the governance indicators. The weights are explained in docs/governance. */
public final class GovernanceScorer {

    private GovernanceScorer() {
    }

    /**
     * Half structural distance, half decisions put in doubt.
     *
     * @param diff null when there is no reference version
     */
    public static double drift(ModelDiff diff, List<DecisionRecord> accepted, List<ReviewAlert> open) {
        double structural = 0;
        if (diff != null) {
            double changed = diff.addedComponents().size() + diff.removedComponents().size() + diff.addedConnections().size()
                    + diff.removedConnections().size()
                    + 0.5 * (diff.modifiedComponents().size() + diff.modifiedConnections().size());
            double total = diff.unchanged() + diff.addedComponents().size() + diff.removedComponents().size()
                    + diff.addedConnections().size() + diff.removedConnections().size() + diff.modifiedComponents().size()
                    + diff.modifiedConnections().size();
            structural = total == 0 ? 0 : changed / total;
        }
        Map<UUID, Double> doubt = new HashMap<>();
        open.forEach(a -> doubt.merge(a.decisionId(), a.classification() == Classification.INCOMPATIBLE ? 1d : 0.5, Math::max));
        double divergence = accepted.isEmpty() ? 0
                : accepted.stream().mapToDouble(d -> doubt.getOrDefault(d.id(), 0d)).sum() / accepted.size();
        return round(100 * (0.5 * structural + 0.5 * divergence));
    }

    public static GovernanceMetrics metrics(List<DecisionRecord> decisions, ArchitectureState state, List<ReviewAlert> open,
                                            double drift) {
        List<DecisionRecord> accepted = decisions.stream().filter(d -> d.status() == DecisionStatus.ACCEPTED).toList();
        Set<UUID> documented = new HashSet<>();
        accepted.forEach(d -> documented.addAll(LinkResolver.components(d, state.model())));
        List<UUID> relevant = state.model().components().stream().filter(c -> Traits.isRuntime(c) && !Traits.isClient(c))
                .map(ComponentNode::id).toList();
        List<UUID> critical = state.dependencies().critical();
        List<UUID> uncovered = critical.stream().filter(id -> !documented.contains(id)).toList();
        Double criticalCoverage = critical.isEmpty() ? null : percent(critical.size() - uncovered.size(), critical.size());

        long current = accepted.stream().filter(d -> !d.reviewState().isPending()).count();
        Double score = null;
        if (!accepted.isEmpty() || !critical.isEmpty()) {
            double freshness = accepted.isEmpty() ? 0 : percent(current, accepted.size());
            double completeness = 100 * accepted.stream().mapToDouble(GovernanceScorer::completeness).average().orElse(0);
            double watched = accepted.isEmpty() ? 0
                    : percent(accepted.stream().filter(d -> !d.governance().triggers().isEmpty()).count(), accepted.size());
            score = round(0.35 * (criticalCoverage == null ? 100 : criticalCoverage) + 0.2 * freshness + 0.2 * completeness
                    + 0.1 * watched + 0.15 * (100 - drift));
        }
        return new GovernanceMetrics(decisions.size(), count(decisions, DecisionRecord::status, DecisionStatus.class),
                accepted.size() - (int) current,
                (int) accepted.stream().filter(d -> d.reviewState() == ReviewState.POTENTIAL_CONFLICT).count(),
                relevant.isEmpty() ? 0 : percent(relevant.stream().filter(documented::contains).count(), relevant.size()),
                criticalCoverage, uncovered, count(open, ReviewAlert::severity, br.com.archstudio.analysis.domain.model.Severity.class),
                drift, score, state.indicators());
    }

    /** Fraction of the parts that make a decision useful to somebody who was not there. */
    static double completeness(DecisionRecord d) {
        var c = d.content();
        List<Boolean> parts = List.of(!c.context().isBlank(), !c.decision().isBlank(), !c.justification().isBlank(),
                !c.alternatives().isEmpty(), !c.positiveConsequences().isEmpty() && !c.negativeConsequences().isEmpty(),
                !c.assumptions().isEmpty(), !d.governance().owners().isEmpty(),
                !d.componentIds().isEmpty() || !d.governance().links().isEmpty());
        return (double) parts.stream().filter(p -> p).count() / parts.size();
    }

    private static <T, E extends Enum<E>> Map<E, Long> count(List<T> items, Function<T, E> key, Class<E> type) {
        return items.stream().collect(Collectors.groupingBy(key, () -> new EnumMap<>(type), Collectors.counting()));
    }

    private static double percent(long part, long total) {
        return round(100.0 * part / total);
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
