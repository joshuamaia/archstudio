package br.com.archstudio.resilience.domain.model;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Deterministic reading of the dependencies of an architecture. */
public record DependencyReport(List<ComponentDependencies> components, List<Cycle> cycles, List<Chain> chains,
                               List<Cascade> cascades, int synchronousConnections, int asynchronousConnections) {

    public enum Concern {
        /** One instance only, and something else stops with it. */
        SINGLE_POINT_OF_FAILURE,
        IN_CYCLE,
        EXCESSIVE_COUPLING,
        NO_REDUNDANCY,
        /** At least half of the components depend on it. */
        CONCENTRATION,
        MISSING_RECOVERY
    }

    /** What is missing for the component to come back by itself or without losing data. */
    public enum Recovery { HEALTH_CHECK, RECOVERY_STRATEGY, BACKUP }

    /**
     * @param hardDependents components that stop when this one stops: synchronous callers without a fallback
     * @param instability    outgoing / (incoming + outgoing); null for an isolated component
     * @param critical       high criticality, or a failure that reaches half of the architecture
     */
    public record ComponentDependencies(UUID componentId, List<UUID> dependencies, List<UUID> dependents,
                                        List<UUID> transitiveDependencies, List<UUID> transitiveDependents,
                                        List<UUID> hardDependents, int synchronousIn, int synchronousOut,
                                        int asynchronousIn, int asynchronousOut, Double instability, boolean redundant,
                                        boolean critical, Set<Concern> concerns, Set<Recovery> missing) {
    }

    public record Cycle(List<UUID> componentIds, boolean synchronous) {
    }

    /** Longest synchronous path that ends in a component which calls nobody else. */
    public record Chain(List<UUID> componentIds, int hops) {
    }

    /** @param share fraction of the runtime components that stop together with the origin */
    public record Cascade(UUID originId, List<UUID> affectedIds, double share) {
    }

    public List<UUID> with(Concern concern) {
        return components.stream().filter(c -> c.concerns().contains(concern)).map(ComponentDependencies::componentId).toList();
    }

    public List<UUID> critical() {
        return components.stream().filter(ComponentDependencies::critical).map(ComponentDependencies::componentId).toList();
    }
}
