package br.com.archstudio.governance.domain.service;

import br.com.archstudio.decision.domain.model.DecisionLink;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.resilience.domain.model.ResiliencePattern;
import br.com.archstudio.resilience.domain.service.PolicyApplier;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Placement;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Turns the links of a decision into elements of a model. The same rule serves both directions of the traceability. */
public final class LinkResolver {

    private LinkResolver() {
    }

    /** Linked components, including the ones that no longer exist in the model when they were linked one by one. */
    public static Set<UUID> components(DecisionRecord decision, ArchitectureModel model) {
        Set<UUID> ids = new LinkedHashSet<>(decision.componentIds());
        connections(decision, model).forEach(id -> model.connections().stream().filter(e -> e.id().equals(id)).forEach(e -> {
            ids.add(e.sourceId());
            ids.add(e.targetId());
        }));
        for (DecisionLink link : decision.governance().links()) {
            model.components().stream().filter(c -> matches(link, c, model)).map(ComponentNode::id).forEach(ids::add);
        }
        return ids;
    }

    public static Set<UUID> connections(DecisionRecord decision, ArchitectureModel model) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (DecisionLink link : decision.governance().links()) {
            if (link.type() == DecisionLink.Type.CONNECTION) {
                ids.add(link.targetId());
            } else if (link.type() == DecisionLink.Type.PATTERN) {
                pattern(link).filter(p -> p.scope() == ResiliencePattern.Scope.CONNECTION).ifPresent(p -> model.connections().stream()
                        .filter(e -> p.appliesTo(e, model) && PolicyApplier.isActive(p, e, model)).map(ConnectionEdge::id).forEach(ids::add));
            }
        }
        return ids;
    }

    static boolean matches(DecisionLink link, ComponentNode c, ArchitectureModel model) {
        if (link.value() == null) {
            return false;
        }
        String wanted = Placement.key(link.value());
        return switch (link.type()) {
            case BOUNDED_CONTEXT -> Placement.keys(c, "boundedContext").contains(wanted);
            case ENVIRONMENT -> Placement.keys(c, "environment").contains(wanted);
            case BUSINESS_FLOW -> Placement.keys(c, "businessFlow").contains(wanted);
            case TECHNOLOGY -> Placement.keys(c, "technology").contains(wanted) || c.type().replace('_', ' ').equalsIgnoreCase(wanted);
            case PATTERN -> pattern(link).filter(p -> p.appliesTo(c) && p.isActive(c.properties())).isPresent();
            case CONNECTION, VERSION -> false;
        };
    }

    private static Optional<ResiliencePattern> pattern(DecisionLink link) {
        return Arrays.stream(ResiliencePattern.values())
                .filter(p -> p.name().replace('_', ' ').equalsIgnoreCase(link.value().replace('_', ' '))).findFirst();
    }
}
