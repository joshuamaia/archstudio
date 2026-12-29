package br.com.archstudio.governance.domain.service;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.decision.domain.model.DecisionLink;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.decision.domain.model.ReviewTrigger.Type;
import br.com.archstudio.governance.domain.model.Evidence;
import br.com.archstudio.governance.domain.model.Hit;
import br.com.archstudio.governance.domain.model.ReviewAlert.Classification;
import br.com.archstudio.resilience.domain.model.DependencyReport.Concern;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;
import br.com.archstudio.versioning.domain.model.ModelDiff;
import br.com.archstudio.versioning.domain.model.ModelDiff.Modified;
import br.com.archstudio.versioning.domain.model.ModelDiff.PropertyChange;
import br.com.archstudio.versioning.domain.service.ModelComparator;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Checks the review triggers of one decision. Changes are measured against its reference version; metrics and dates use
 * the current state. Everything reported carries the values that prove it.
 */
public final class TriggerEvaluator {

    private static final Set<String> SCALING = Set.of("replicas", "autoscaling", "maxReplicas", "loadBalancing");
    private static final Set<String> TECHNOLOGY = Set.of("type", "technology");

    private final DecisionRecord decision;
    private final ArchitectureState reference;
    private final ArchitectureState current;
    private final String requirementsHash;
    private final LocalDate today;
    private final ModelDiff diff;
    private final Set<UUID> linked;
    private final Set<UUID> linkedConnections;
    private final Map<UUID, String> names = new LinkedHashMap<>();
    private final List<Hit> hits = new ArrayList<>();

    private TriggerEvaluator(DecisionRecord decision, ArchitectureState reference, ArchitectureState current,
                             String requirementsHash, LocalDate today) {
        this.decision = decision;
        this.reference = reference;
        this.current = current;
        this.requirementsHash = requirementsHash;
        this.today = today;
        this.diff = reference == null ? null : ModelComparator.compare(reference.model(), current.model());
        this.linked = new HashSet<>(LinkResolver.components(decision, current.model()));
        this.linkedConnections = LinkResolver.connections(decision, current.model());
        if (reference != null) {
            linked.addAll(LinkResolver.components(decision, reference.model()));
            name(reference.model());
        }
        name(current.model());
    }

    /** @param reference null when no version was published: changes cannot be measured, but metrics and dates can */
    public static List<Hit> evaluate(DecisionRecord decision, ArchitectureState reference, ArchitectureState current,
                                     String requirementsHash, LocalDate today) {
        return new TriggerEvaluator(decision, reference, current, requirementsHash, today).run();
    }

    private void name(ArchitectureModel model) {
        model.components().forEach(c -> names.put(c.id(), c.name()));
        model.connections().forEach(e -> names.put(e.id(), names.get(e.sourceId()) + " → " + names.get(e.targetId())));
    }

    private List<Hit> run() {
        decision.governance().triggers().forEach(this::check);
        checkMissingComponents();
        checkAbandonedTechnologies();
        return hits;
    }

    private void check(ReviewTrigger t) {
        if (t.type().isMetric()) {
            checkMetric(t);
        } else if (t.type().isDate()) {
            if (!t.dueOn().isAfter(today)) {
                hit(t, "date", t.value(), today.toString(), List.of(), List.of());
            }
        } else if (t.type() == Type.REQUIREMENTS_CHANGED) {
            String known = decision.governance().requirementsHash();
            if (known != null && !known.equals(requirementsHash)) {
                hit(t, "requirements", "", "", List.of(), List.of());
            }
        } else if (t.type().isChange() && diff != null) {
            checkChange(t);
        }
    }

    private void checkChange(ReviewTrigger t) {
        Predicate<UUID> scope = id -> t.targetId() == null ? linked.contains(id) : t.targetId().equals(id);
        switch (t.type()) {
            case TECHNOLOGY_CHANGED -> modified(t, diff.modifiedComponents(), scope, TECHNOLOGY);
            case SCALING_STRATEGY_CHANGED -> modified(t, diff.modifiedComponents(), scope, SCALING);
            case PROVIDER_CHANGED -> modified(t, diff.modifiedComponents(),
                    id -> scope.test(id) || t.targetId() == null && linked.isEmpty(), Set.of("provider"));
            case PROTOCOL_CHANGED -> modified(t, diff.modifiedConnections(), id -> touches(id, t, scope), Set.of("protocol"));
            case COMMUNICATION_STYLE_CHANGED -> modified(t, diff.modifiedConnections(), id -> touches(id, t, scope), Set.of("async"));
            case COMPONENT_REMOVED -> diff.removedComponents().stream().filter(c -> scope.test(c.id()))
                    .forEach(c -> hit(t, c.id().toString(), c.name(), "", List.of(c.id()), List.of()));
            case DEPENDENCY_ADDED -> diff.addedConnections().stream().filter(e -> scope.test(e.sourceId()))
                    .forEach(e -> hit(t, e.id().toString(), "", names.get(e.id()) + " (" + e.protocol() + ")",
                            List.of(e.sourceId(), e.targetId()), List.of(e.id())));
            case SERVICE_ADDED -> diff.addedComponents().stream().filter(Traits::isService)
                    .forEach(c -> hit(t, c.id().toString(), "", c.name(), List.of(c.id()), List.of()));
            case DATABASE_CHANGED -> checkDatabases(t, scope);
            case NEW_SINGLE_POINT_OF_FAILURE -> {
                List<UUID> before = reference.dependencies().with(Concern.SINGLE_POINT_OF_FAILURE);
                current.dependencies().with(Concern.SINGLE_POINT_OF_FAILURE).stream().filter(id -> !before.contains(id))
                        .filter(id -> t.targetId() == null || t.targetId().equals(id))
                        .forEach(id -> hit(t, id.toString(), "", names.get(id), List.of(id), List.of()));
            }
            default -> { }
        }
    }

    private boolean touches(UUID connection, ReviewTrigger t, Predicate<UUID> scope) {
        if (connection.equals(t.targetId()) || t.targetId() == null && linkedConnections.contains(connection)) {
            return true;
        }
        return current.model().connections().stream().filter(e -> e.id().equals(connection))
                .anyMatch(e -> scope.test(e.sourceId()) || scope.test(e.targetId()));
    }

    private void modified(ReviewTrigger t, List<Modified> candidates, Predicate<UUID> scope, Set<String> properties) {
        for (Modified m : candidates) {
            if (!scope.test(m.id())) {
                continue;
            }
            List<PropertyChange> changes = m.changes().stream().filter(c -> properties.contains(c.property())).toList();
            if (!changes.isEmpty()) {
                boolean component = current.model().component(m.id()).isPresent();
                hit(t, m.id().toString(), describe(changes, false), describe(changes, true),
                        component ? List.of(m.id()) : endpoints(m.id()), component ? List.of() : List.of(m.id()));
            }
        }
    }

    private List<UUID> endpoints(UUID connection) {
        return current.model().connections().stream().filter(e -> e.id().equals(connection))
                .flatMap(e -> java.util.stream.Stream.of(e.sourceId(), e.targetId())).toList();
    }

    private static String describe(List<PropertyChange> changes, boolean after) {
        return String.join(", ", changes.stream()
                .map(c -> c.property() + "=" + java.util.Objects.requireNonNullElse(after ? c.after() : c.before(), "—")).toList());
    }

    private void checkDatabases(ReviewTrigger t, Predicate<UUID> scope) {
        Map<UUID, String> before = databases(reference.model(), scope);
        Map<UUID, String> after = databases(current.model(), scope);
        if (!before.equals(after)) {
            Set<UUID> changed = new HashSet<>(before.keySet());
            changed.addAll(after.keySet());
            changed.removeIf(id -> java.util.Objects.equals(before.get(id), after.get(id)));
            hit(t, "databases", String.join(", ", new TreeSet<>(before.values())), String.join(", ", new TreeSet<>(after.values())),
                    changed.stream().sorted().toList(), List.of());
        }
    }

    /** Data stores in scope and the ones used directly by the components in scope. */
    private static Map<UUID, String> databases(ArchitectureModel model, Predicate<UUID> scope) {
        Map<UUID, ComponentNode> nodes = model.componentsById();
        Map<UUID, String> found = new LinkedHashMap<>();
        java.util.stream.Stream.concat(model.components().stream().map(ComponentNode::id).filter(scope),
                        model.connections().stream().filter(e -> scope.test(e.sourceId())).map(ConnectionEdge::targetId))
                .map(nodes::get).filter(Traits::isDataStore).forEach(c -> found.put(c.id(), c.text("technology").orElse(c.type())));
        return found;
    }

    private void checkMetric(ReviewTrigger t) {
        if (t.type() == Type.INDICATOR) {
            measure(t, "indicator", current.indicator(t.subject()), List.of(), List.of());
            return;
        }
        for (ConnectionEdge e : current.model().connections()) {
            if (t.type() == Type.PROPERTY && e.id().equals(t.targetId())) {
                measure(t, e.id().toString(), e.properties().get(t.subject()), List.of(e.sourceId(), e.targetId()), List.of(e.id()));
            }
        }
        for (ComponentNode c : current.model().components()) {
            if (t.targetId() == null ? !linked.contains(c.id()) : !t.targetId().equals(c.id())) {
                continue;
            }
            measure(t, c.id().toString(), switch (t.type()) {
                case INSTANCES -> c.replicas();
                case COUPLING -> current.model().connections().stream()
                        .filter(e -> e.sourceId().equals(c.id()) || e.targetId().equals(c.id())).count();
                default -> c.properties().get(t.subject());
            }, List.of(c.id()), List.of());
        }
    }

    /** A value that was not informed proves nothing, so it raises nothing. */
    private void measure(ReviewTrigger t, String key, Object value, List<UUID> components, List<UUID> connections) {
        if (value != null && t.matches(value)) {
            hit(t, key, rule(t), String.valueOf(value), components, connections);
        }
    }

    static String rule(ReviewTrigger t) {
        String symbol = switch (t.operator()) {
            case GT -> ">";
            case GTE -> "≥";
            case LT -> "<";
            case LTE -> "≤";
            case EQ -> "=";
            case NEQ -> "≠";
        };
        return (t.subject() == null ? "" : t.subject() + " ") + symbol + " " + t.value();
    }

    /** Applies to every decision: it cannot be about something that does not exist any more. */
    private void checkMissingComponents() {
        boolean watched = decision.governance().triggers().stream().anyMatch(t -> t.type() == Type.COMPONENT_REMOVED && t.targetId() == null);
        if (watched && reference != null) {
            return;
        }
        decision.componentIds().stream().filter(id -> current.model().component(id).isEmpty())
                .filter(id -> decision.governance().triggers().stream()
                        .noneMatch(t -> t.type() == Type.COMPONENT_REMOVED && id.equals(t.targetId()) && reference != null))
                .forEach(id -> implicit(Type.COMPONENT_REMOVED, id.toString(), names.getOrDefault(id, ""), List.of(id)));
    }

    private void checkAbandonedTechnologies() {
        if (reference == null) {
            return;
        }
        for (DecisionLink link : decision.governance().links()) {
            if (link.type() == DecisionLink.Type.TECHNOLOGY && uses(reference, link) && !uses(current, link)) {
                implicit(Type.TECHNOLOGY_CHANGED, link.value(), link.value(), List.of());
            }
        }
    }

    private static boolean uses(ArchitectureState state, DecisionLink link) {
        return state.model().components().stream().anyMatch(c -> LinkResolver.matches(link, c, state.model()));
    }

    private void implicit(Type type, String key, String expected, List<UUID> components) {
        hits.add(new Hit(null, type, Severity.HIGH, Classification.NEEDS_EVALUATION, "linked:" + type + ":" + key,
                evidence(expected, "", components, List.of())));
    }

    private void hit(ReviewTrigger t, String key, String expected, String observed, List<UUID> components, List<UUID> connections) {
        hits.add(new Hit(t.id(), t.type(), t.severity(), classification(t), t.id() + ":" + key,
                evidence(expected, observed, components, connections)));
    }

    static Classification classification(ReviewTrigger t) {
        return t.strict() ? Classification.INCOMPATIBLE : Classification.NEEDS_EVALUATION;
    }

    private Evidence evidence(String expected, String observed, List<UUID> components, List<UUID> connections) {
        Map<UUID, String> mentioned = new LinkedHashMap<>();
        java.util.stream.Stream.concat(components.stream(), connections.stream()).filter(names::containsKey)
                .forEach(id -> mentioned.put(id, names.get(id)));
        return new Evidence(expected, observed, components, connections, mentioned, null, null,
                reference == null ? null : reference.versionNumber());
    }
}
