package br.com.archstudio.governance.domain.service;

import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.governance.domain.model.DecisionConflict;
import br.com.archstudio.shared.domain.model.ArchitectureModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Finds pairs of accepted decisions that no architecture can satisfy together: a strict trigger forbids a range of
 * values, and what the two decisions allow for the same component has nothing in common.
 */
public final class ConflictDetector {

    /** Values allowed by a strict trigger. */
    private record Allowed(double low, boolean lowIncluded, double high, boolean highIncluded) {

        static Allowed by(ReviewTrigger t) {
            double v = ReviewTrigger.number(t.value());
            return switch (t.operator()) {
                case GT -> new Allowed(Double.NEGATIVE_INFINITY, false, v, true);
                case GTE -> new Allowed(Double.NEGATIVE_INFINITY, false, v, false);
                case LT -> new Allowed(v, true, Double.POSITIVE_INFINITY, false);
                case LTE -> new Allowed(v, false, Double.POSITIVE_INFINITY, false);
                case NEQ -> new Allowed(v, true, v, true);
                case EQ -> new Allowed(Double.NEGATIVE_INFINITY, false, Double.POSITIVE_INFINITY, false);
            };
        }

        boolean isDisjoint(Allowed o) {
            return isBelow(o) || o.isBelow(this);
        }

        private boolean isBelow(Allowed o) {
            return high < o.low || high == o.low && !(highIncluded && o.lowIncluded);
        }
    }

    private ConflictDetector() {
    }

    public static List<DecisionConflict> detect(List<DecisionRecord> decisions, ArchitectureModel model) {
        List<DecisionRecord> accepted = decisions.stream().filter(d -> d.status() == DecisionStatus.ACCEPTED).toList();
        List<DecisionConflict> conflicts = new ArrayList<>();
        for (int i = 0; i < accepted.size(); i++) {
            for (int j = i + 1; j < accepted.size(); j++) {
                compare(accepted.get(i), accepted.get(j), model, conflicts);
            }
        }
        return conflicts;
    }

    private static void compare(DecisionRecord a, DecisionRecord b, ArchitectureModel model, List<DecisionConflict> conflicts) {
        for (ReviewTrigger x : rules(a)) {
            for (ReviewTrigger y : rules(b)) {
                if (x.type() != y.type() || !Objects.equals(x.subject(), y.subject()) || !Allowed.by(x).isDisjoint(Allowed.by(y))) {
                    continue;
                }
                Set<UUID> shared = scope(a, x, model);
                shared.retainAll(scope(b, y, model));
                if (!shared.isEmpty() || x.type() == ReviewTrigger.Type.INDICATOR) {
                    conflicts.add(new DecisionConflict(a.id(), b.id(), shared.stream().findFirst().orElse(null), x.type(),
                            x.subject(), TriggerEvaluator.rule(x), TriggerEvaluator.rule(y)));
                }
            }
        }
    }

    private static List<ReviewTrigger> rules(DecisionRecord d) {
        return d.governance().triggers().stream().filter(t -> t.strict() && t.type().isMetric()
                && ReviewTrigger.number(t.value()) != null).toList();
    }

    private static Set<UUID> scope(DecisionRecord d, ReviewTrigger t, ArchitectureModel model) {
        return t.targetId() == null ? new java.util.LinkedHashSet<>(LinkResolver.components(d, model))
                : new java.util.LinkedHashSet<>(Set.of(t.targetId()));
    }
}
