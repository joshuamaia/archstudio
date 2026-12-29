package br.com.archstudio.resilience.domain.service;

import br.com.archstudio.resilience.domain.model.DependencyReport;
import br.com.archstudio.resilience.domain.model.DependencyReport.Cascade;
import br.com.archstudio.resilience.domain.model.DependencyReport.Chain;
import br.com.archstudio.resilience.domain.model.DependencyReport.ComponentDependencies;
import br.com.archstudio.resilience.domain.model.DependencyReport.Concern;
import br.com.archstudio.resilience.domain.model.DependencyReport.Cycle;
import br.com.archstudio.resilience.domain.model.DependencyReport.Recovery;
import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Graph algorithms only: breadth-first search, strongly connected components and longest paths. No model is involved. */
public final class DependencyAnalyzer {

    static final int COUPLING_LIMIT = 7;
    static final double CONCENTRATION_SHARE = 0.5;
    private static final int LISTED = 10;

    private DependencyAnalyzer() {
    }

    public static DependencyReport analyse(ArchitectureModel model) {
        ArchitectureGraph graph = runtime(model);
        ArchitectureGraph sync = graph.filterEdges(ConnectionEdge::sync);
        ArchitectureGraph hard = hardGraph(graph);
        List<List<UUID>> cycles = graph.cycles();
        Set<UUID> inCycle = new HashSet<>();
        cycles.forEach(inCycle::addAll);
        Set<Set<UUID>> syncCycles = new HashSet<>();
        sync.cycles().forEach(c -> syncCycles.add(Set.copyOf(c)));
        int others = Math.max(1, graph.nodes().size() - 1);

        List<ComponentDependencies> components = graph.nodes().stream().map(c -> describe(c, graph, hard, inCycle, others)).toList();
        List<Cascade> cascades = components.stream().filter(c -> !c.hardDependents().isEmpty())
                .map(c -> new Cascade(c.componentId(), c.hardDependents(), share(c.hardDependents().size(), others)))
                .sorted(Comparator.comparingDouble(Cascade::share).reversed()).limit(LISTED).toList();
        return new DependencyReport(components,
                cycles.stream().map(c -> new Cycle(c, syncCycles.contains(Set.copyOf(c)))).toList(), chains(sync), cascades,
                sync.edges().size(), graph.edges().size() - sync.edges().size());
    }

    static ArchitectureGraph runtime(ArchitectureModel model) {
        return ArchitectureGraph.of(model).filterNodes(Traits::isRuntime);
    }

    /** Only the calls whose failure is a failure of the caller. */
    static ArchitectureGraph hardGraph(ArchitectureGraph graph) {
        return graph.filterEdges(e -> e.sync() && !e.flag("fallback").orElse(false) && !cacheAside(graph, e));
    }

    private static boolean cacheAside(ArchitectureGraph graph, ConnectionEdge e) {
        return Traits.isCache(graph.node(e.targetId()))
                && graph.out(e.sourceId()).stream().anyMatch(x -> Traits.isDataStore(graph.node(x.targetId())));
    }

    /** Several instances, or an operator that takes care of it. */
    public static boolean redundant(ComponentNode c) {
        return Traits.isClient(c) || Traits.isManaged(c) || Traits.isExternal(c) || c.replicas() > 1;
    }

    private static ComponentDependencies describe(ComponentNode c, ArchitectureGraph graph, ArchitectureGraph hard,
                                                  Set<UUID> inCycle, int others) {
        UUID id = c.id();
        List<ConnectionEdge> in = graph.in(id);
        List<ConnectionEdge> out = graph.out(id);
        Set<UUID> hardDependents = hard.transitiveDependents(id);
        Set<UUID> dependents = graph.transitiveDependents(id);
        boolean redundant = redundant(c);
        boolean owned = !Traits.isClient(c) && !Traits.isExternal(c);

        Set<Recovery> missing = EnumSet.noneOf(Recovery.class);
        if (owned && !Traits.isManaged(c) && !Traits.isDeadLetter(c)) {
            if (!c.flag("healthCheck").orElse(false)) {
                missing.add(Recovery.HEALTH_CHECK);
            }
            if (c.text("recoveryStrategy").filter(s -> !s.equals("NONE")).isEmpty()) {
                missing.add(Recovery.RECOVERY_STRATEGY);
            }
            if (Traits.isDataStore(c) && !c.flag("backup").orElse(false)) {
                missing.add(Recovery.BACKUP);
            }
        }
        double reach = share(hardDependents.size(), others);
        Set<Concern> concerns = EnumSet.noneOf(Concern.class);
        add(concerns, Concern.SINGLE_POINT_OF_FAILURE, !redundant && !hardDependents.isEmpty());
        add(concerns, Concern.IN_CYCLE, inCycle.contains(id));
        add(concerns, Concern.EXCESSIVE_COUPLING, in.size() + out.size() >= COUPLING_LIMIT);
        add(concerns, Concern.NO_REDUNDANCY, !redundant);
        add(concerns, Concern.CONCENTRATION, graph.nodes().size() >= 5 && owned
                && share(dependents.size(), others) >= CONCENTRATION_SHARE);
        add(concerns, Concern.MISSING_RECOVERY, !missing.isEmpty());

        int degree = in.size() + out.size();
        return new ComponentDependencies(id, ids(out, true), ids(in, false), List.copyOf(graph.transitiveDependencies(id)),
                List.copyOf(dependents), List.copyOf(hardDependents), count(in, true), count(out, true), count(in, false),
                count(out, false), degree == 0 ? null : Math.round(100.0 * out.size() / degree) / 100.0, redundant,
                c.criticality().isElevated() && !Traits.isClient(c) || owned && reach >= CONCENTRATION_SHARE, concerns, missing);
    }

    private static void add(Set<Concern> concerns, Concern concern, boolean present) {
        if (present) {
            concerns.add(concern);
        }
    }

    private static List<UUID> ids(List<ConnectionEdge> edges, boolean targets) {
        return edges.stream().map(e -> targets ? e.targetId() : e.sourceId()).distinct().toList();
    }

    private static int count(List<ConnectionEdge> edges, boolean sync) {
        return (int) edges.stream().filter(e -> e.sync() == sync).count();
    }

    static double share(int part, int total) {
        return total <= 0 ? 0 : Math.round(1000.0 * part / total) / 1000.0;
    }

    /** Longest path to each final component, by dynamic programming over a topological order. */
    private static List<Chain> chains(ArchitectureGraph sync) {
        Set<UUID> back = sync.backEdges();
        ArchitectureGraph dag = sync.filterEdges(e -> !back.contains(e.id()));
        Map<UUID, Integer> length = new HashMap<>();
        Map<UUID, UUID> previous = new HashMap<>();
        List<Chain> chains = new ArrayList<>();
        for (UUID v : dag.topologicalOrder().orElseThrow()) {
            int here = length.getOrDefault(v, 0);
            for (ConnectionEdge e : dag.out(v)) {
                if (here + 1 > length.getOrDefault(e.targetId(), 0)) {
                    length.put(e.targetId(), here + 1);
                    previous.put(e.targetId(), v);
                }
            }
            if (dag.out(v).isEmpty() && here > 0) {
                chains.add(new Chain(path(v, previous), here));
            }
        }
        return chains.stream().sorted(Comparator.comparingInt(Chain::hops).reversed()).limit(LISTED).toList();
    }

    static List<UUID> path(UUID end, Map<UUID, UUID> previous) {
        List<UUID> path = new ArrayList<>();
        for (UUID v = end; v != null; v = previous.get(v)) {
            path.add(v);
        }
        Collections.reverse(path);
        return path;
    }

    static double average(Collection<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }
}
