package br.com.archstudio.shared.domain.graph;

import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleBiFunction;

/**
 * Deterministic propagation of an arrival rate through the graph. The entry rate is split evenly between entry points;
 * each connection carries {@code sourceRate x callsPerRequest}. Edges that close a cycle are skipped, otherwise a
 * cycle would amplify traffic without bound.
 *
 * <p>When a service reads from both a cache and a data store, the read traffic of the data store is reduced by the
 * cache hit ratio (cache-aside).
 */
public final class TrafficModel {

    private final ArchitectureGraph dag;
    private final List<UUID> order;
    private final List<ComponentNode> entries;

    public TrafficModel(ArchitectureGraph graph) {
        Set<UUID> back = graph.backEdges();
        this.dag = graph.filterEdges(e -> !back.contains(e.id())
                && Traits.isRuntime(graph.node(e.sourceId())) && Traits.isRuntime(graph.node(e.targetId())));
        this.order = dag.topologicalOrder().orElseThrow();
        this.entries = graph.entryPoints();
    }

    public List<ComponentNode> entries() {
        return entries;
    }

    public ArchitectureGraph graph() {
        return dag;
    }

    public Map<UUID, Double> propagate(double entryRps, Double cacheHitRatio) {
        return propagate(entryRps, (e, rate) -> rate * e.callsPerRequest() * cacheFactor(e, cacheHitRatio));
    }

    /** Same traversal with a caller-provided edge function, used by the simulator to apply faults and retries. */
    public Map<UUID, Double> propagate(double entryRps, ToDoubleBiFunction<ConnectionEdge, Double> edgeRate) {
        Map<UUID, Double> rate = new HashMap<>();
        for (ComponentNode entry : entries) {
            rate.merge(entry.id(), entryRps / entries.size(), Double::sum);
        }
        Map<UUID, Double> result = new LinkedHashMap<>();
        for (UUID v : order) {
            double current = rate.getOrDefault(v, 0d);
            result.put(v, current);
            for (ConnectionEdge e : dag.out(v)) {
                rate.merge(e.targetId(), edgeRate.applyAsDouble(e, current), Double::sum);
            }
        }
        return result;
    }

    /** 1 for ordinary edges; {@code 1 - hitRatio} for a data store read by a service that also uses a cache. */
    public double cacheFactor(ConnectionEdge e, Double cacheHitRatio) {
        if (e.async() || !Traits.isDataStore(dag.node(e.targetId()))) {
            return 1;
        }
        return dag.out(e.sourceId()).stream()
                .map(x -> dag.node(x.targetId()))
                .filter(Traits::isCache)
                .findFirst()
                .map(cache -> 1 - clamp(cacheHitRatio != null ? cacheHitRatio : cache.number("cacheHitRatio").orElse(0)))
                .orElse(1d);
    }

    private static double clamp(double ratio) {
        return Math.min(1, Math.max(0, ratio));
    }
}
