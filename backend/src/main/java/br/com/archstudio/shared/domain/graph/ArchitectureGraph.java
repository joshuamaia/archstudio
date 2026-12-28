package br.com.archstudio.shared.domain.graph;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Directed graph view of an architecture. All traversals are iterative (no recursion) so that deep chains cannot
 * overflow the stack, and they follow insertion order so that results are deterministic.
 */
public final class ArchitectureGraph {

    private final Map<UUID, ComponentNode> nodes = new LinkedHashMap<>();
    private final Map<UUID, List<ConnectionEdge>> outgoing = new HashMap<>();
    private final Map<UUID, List<ConnectionEdge>> incoming = new HashMap<>();
    private final List<ConnectionEdge> edges = new ArrayList<>();

    private ArchitectureGraph(Collection<ComponentNode> components, Collection<ConnectionEdge> connections) {
        for (ComponentNode c : components) {
            nodes.put(c.id(), c);
            outgoing.put(c.id(), new ArrayList<>());
            incoming.put(c.id(), new ArrayList<>());
        }
        for (ConnectionEdge e : connections) {
            if (nodes.containsKey(e.sourceId()) && nodes.containsKey(e.targetId())) {
                edges.add(e);
                outgoing.get(e.sourceId()).add(e);
                incoming.get(e.targetId()).add(e);
            }
        }
    }

    public static ArchitectureGraph of(ArchitectureModel model) {
        return new ArchitectureGraph(model.components(), model.connections());
    }

    /** Same nodes, keeping only the edges accepted by the filter (for example, synchronous calls). */
    public ArchitectureGraph filterEdges(Predicate<ConnectionEdge> filter) {
        return new ArchitectureGraph(nodes.values(), edges.stream().filter(filter).toList());
    }

    /** Subgraph induced by the accepted nodes. */
    public ArchitectureGraph filterNodes(Predicate<ComponentNode> filter) {
        return new ArchitectureGraph(nodes.values().stream().filter(filter).toList(), edges);
    }

    public Collection<ComponentNode> nodes() {
        return Collections.unmodifiableCollection(nodes.values());
    }

    public List<ConnectionEdge> edges() {
        return Collections.unmodifiableList(edges);
    }

    public ComponentNode node(UUID id) {
        return nodes.get(id);
    }

    public List<ConnectionEdge> out(UUID id) {
        return outgoing.getOrDefault(id, List.of());
    }

    public List<ConnectionEdge> in(UUID id) {
        return incoming.getOrDefault(id, List.of());
    }

    public int degree(UUID id) {
        return out(id).size() + in(id).size();
    }

    /** Depth-first pre-order from the given node. */
    public List<UUID> depthFirst(UUID start) {
        List<UUID> order = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        Deque<UUID> stack = new ArrayDeque<>();
        stack.push(start);
        while (!stack.isEmpty()) {
            UUID current = stack.pop();
            if (!nodes.containsKey(current) || !seen.add(current)) {
                continue;
            }
            order.add(current);
            List<ConnectionEdge> next = out(current);
            for (int i = next.size() - 1; i >= 0; i--) {
                stack.push(next.get(i).targetId());
            }
        }
        return order;
    }

    /** Breadth-first search. Returns every reachable node with its distance in hops from the closest start node. */
    public Map<UUID, Integer> breadthFirst(Collection<UUID> starts) {
        return bfs(starts, true, null);
    }

    /** Everything the node transitively depends on, excluding itself. */
    public Set<UUID> transitiveDependencies(UUID id) {
        Set<UUID> reached = new LinkedHashSet<>(bfs(List.of(id), true, null).keySet());
        reached.remove(id);
        return reached;
    }

    /** Everything that transitively depends on the node, excluding itself. */
    public Set<UUID> transitiveDependents(UUID id) {
        Set<UUID> reached = new LinkedHashSet<>(bfs(List.of(id), false, null).keySet());
        reached.remove(id);
        return reached;
    }

    private Map<UUID, Integer> bfs(Collection<UUID> starts, boolean forward, UUID removed) {
        Map<UUID, Integer> distance = new LinkedHashMap<>();
        Deque<UUID> queue = new ArrayDeque<>();
        for (UUID s : starts) {
            if (nodes.containsKey(s) && !s.equals(removed) && distance.putIfAbsent(s, 0) == null) {
                queue.add(s);
            }
        }
        while (!queue.isEmpty()) {
            UUID current = queue.poll();
            for (ConnectionEdge e : forward ? out(current) : in(current)) {
                UUID next = forward ? e.targetId() : e.sourceId();
                if (!next.equals(removed) && !distance.containsKey(next)) {
                    distance.put(next, distance.get(current) + 1);
                    queue.add(next);
                }
            }
        }
        return distance;
    }

    /**
     * Entry points: clients, components flagged {@code entryPoint}, or - when neither exists - runtime components
     * nobody calls but which call something else.
     */
    public List<ComponentNode> entryPoints() {
        List<ComponentNode> declared = nodes.values().stream()
                .filter(c -> c.flag("entryPoint").orElse(false) || (Traits.isClient(c) && in(c.id()).isEmpty())).toList();
        if (!declared.isEmpty()) {
            return declared;
        }
        return nodes.values().stream()
                .filter(c -> Traits.isRuntime(c) && in(c.id()).isEmpty() && !out(c.id()).isEmpty()).toList();
    }

    /** Tarjan's strongly connected components, iterative formulation. O(V + E). */
    public List<List<UUID>> stronglyConnectedComponents() {
        Map<UUID, Integer> index = new HashMap<>();
        Map<UUID, Integer> low = new HashMap<>();
        Set<UUID> onStack = new HashSet<>();
        Deque<UUID> stack = new ArrayDeque<>();
        List<List<UUID>> result = new ArrayList<>();
        int counter = 0;
        for (UUID root : nodes.keySet()) {
            if (index.containsKey(root)) {
                continue;
            }
            Deque<UUID> callStack = new ArrayDeque<>();
            Map<UUID, Integer> cursor = new HashMap<>();
            callStack.push(root);
            while (!callStack.isEmpty()) {
                UUID v = callStack.peek();
                if (!index.containsKey(v)) {
                    index.put(v, counter);
                    low.put(v, counter++);
                    stack.push(v);
                    onStack.add(v);
                }
                int i = cursor.getOrDefault(v, 0);
                if (i < out(v).size()) {
                    cursor.put(v, i + 1);
                    UUID w = out(v).get(i).targetId();
                    if (!index.containsKey(w)) {
                        callStack.push(w);
                    } else if (onStack.contains(w)) {
                        low.merge(v, index.get(w), Math::min);
                    }
                    continue;
                }
                callStack.pop();
                if (!callStack.isEmpty()) {
                    low.merge(callStack.peek(), low.get(v), Math::min);
                }
                if (low.get(v).equals(index.get(v))) {
                    List<UUID> component = new ArrayList<>();
                    UUID w;
                    do {
                        w = stack.pop();
                        onStack.remove(w);
                        component.add(w);
                    } while (!w.equals(v));
                    Collections.reverse(component);
                    result.add(component);
                }
            }
        }
        return result;
    }

    /** Strongly connected components that contain a cycle (more than one node, or a self-loop). */
    public List<List<UUID>> cycles() {
        return stronglyConnectedComponents().stream()
                .filter(c -> c.size() > 1 || out(c.getFirst()).stream().anyMatch(e -> e.targetId().equals(c.getFirst())))
                .toList();
    }

    /** Kahn's topological ordering. Empty when the graph has a cycle, because no such ordering exists. */
    public Optional<List<UUID>> topologicalOrder() {
        Map<UUID, Integer> inDegree = new HashMap<>();
        Deque<UUID> ready = new ArrayDeque<>();
        for (UUID id : nodes.keySet()) {
            inDegree.put(id, in(id).size());
            if (in(id).isEmpty()) {
                ready.add(id);
            }
        }
        List<UUID> order = new ArrayList<>();
        while (!ready.isEmpty()) {
            UUID v = ready.poll();
            order.add(v);
            for (ConnectionEdge e : out(v)) {
                if (inDegree.merge(e.targetId(), -1, Integer::sum) == 0) {
                    ready.add(e.targetId());
                }
            }
        }
        return order.size() == nodes.size() ? Optional.of(order) : Optional.empty();
    }

    /** Edges that close a cycle in a depth-first traversal. Removing them leaves an acyclic graph. */
    public Set<UUID> backEdges() {
        Set<UUID> result = new HashSet<>();
        Map<UUID, Integer> state = new HashMap<>();
        List<UUID> roots = new ArrayList<>(entryPoints().stream().map(ComponentNode::id).toList());
        roots.addAll(nodes.keySet());
        for (UUID root : roots) {
            if (state.containsKey(root)) {
                continue;
            }
            Deque<UUID> stack = new ArrayDeque<>();
            Map<UUID, Integer> cursor = new HashMap<>();
            stack.push(root);
            state.put(root, 1);
            while (!stack.isEmpty()) {
                UUID v = stack.peek();
                int i = cursor.getOrDefault(v, 0);
                if (i == out(v).size()) {
                    state.put(v, 2);
                    stack.pop();
                    continue;
                }
                cursor.put(v, i + 1);
                ConnectionEdge e = out(v).get(i);
                Integer s = state.get(e.targetId());
                if (s == null) {
                    state.put(e.targetId(), 1);
                    stack.push(e.targetId());
                } else if (s == 1) {
                    result.add(e.id());
                }
            }
        }
        return result;
    }

    /** Undirected (weakly) connected components, largest first. */
    public List<Set<UUID>> weaklyConnectedComponents() {
        Set<UUID> seen = new HashSet<>();
        List<Set<UUID>> result = new ArrayList<>();
        for (UUID start : nodes.keySet()) {
            if (!seen.add(start)) {
                continue;
            }
            Set<UUID> component = new LinkedHashSet<>();
            Deque<UUID> queue = new ArrayDeque<>(List.of(start));
            while (!queue.isEmpty()) {
                UUID v = queue.poll();
                component.add(v);
                for (UUID w : neighbours(v)) {
                    if (seen.add(w)) {
                        queue.add(w);
                    }
                }
            }
            result.add(component);
        }
        result.sort((a, b) -> Integer.compare(b.size(), a.size()));
        return result;
    }

    private List<UUID> neighbours(UUID id) {
        List<UUID> result = new ArrayList<>();
        out(id).forEach(e -> result.add(e.targetId()));
        in(id).forEach(e -> result.add(e.sourceId()));
        return result;
    }

    /** Articulation points of the underlying undirected graph (Tarjan low-link, iterative). O(V + E). */
    public Set<UUID> articulationPoints() {
        Map<UUID, Integer> depth = new HashMap<>();
        Map<UUID, Integer> low = new HashMap<>();
        Map<UUID, UUID> parent = new HashMap<>();
        Set<UUID> result = new LinkedHashSet<>();
        for (UUID root : nodes.keySet()) {
            if (depth.containsKey(root)) {
                continue;
            }
            int rootChildren = 0;
            Deque<UUID> stack = new ArrayDeque<>();
            Map<UUID, Integer> cursor = new HashMap<>();
            stack.push(root);
            depth.put(root, 0);
            low.put(root, 0);
            while (!stack.isEmpty()) {
                UUID v = stack.peek();
                List<UUID> next = neighbours(v);
                int i = cursor.getOrDefault(v, 0);
                if (i < next.size()) {
                    cursor.put(v, i + 1);
                    UUID w = next.get(i);
                    if (!depth.containsKey(w)) {
                        parent.put(w, v);
                        depth.put(w, depth.get(v) + 1);
                        low.put(w, depth.get(w));
                        stack.push(w);
                        if (v.equals(root)) {
                            rootChildren++;
                        }
                    } else if (!w.equals(parent.get(v))) {
                        low.merge(v, depth.get(w), Math::min);
                    }
                    continue;
                }
                stack.pop();
                UUID p = parent.get(v);
                if (p != null) {
                    low.merge(p, low.get(v), Math::min);
                    if (!p.equals(root) && low.get(v) >= depth.get(p)) {
                        result.add(p);
                    }
                }
            }
            if (rootChildren > 1) {
                result.add(root);
            }
        }
        return result;
    }

    /**
     * Nodes that become unreachable from the entry points when {@code removed} fails. Unlike articulation points this
     * respects edge direction, so it answers "what does the user lose?" rather than "does the drawing split?".
     */
    public Set<UUID> lostWhenRemoved(Collection<UUID> entryPoints, UUID removed) {
        Set<UUID> lost = new LinkedHashSet<>(bfs(entryPoints, true, null).keySet());
        lost.removeAll(bfs(entryPoints, true, removed).keySet());
        lost.remove(removed);
        return lost;
    }

    /** A path through the graph with its accumulated weight. */
    public record WeightedPath(List<UUID> nodes, double weight) {
    }

    /**
     * Critical (heaviest) path from the entry points, by dynamic programming over a topological order. Back edges are
     * ignored so the result is defined for cyclic graphs too.
     */
    public Optional<WeightedPath> criticalPath(java.util.function.ToDoubleFunction<ComponentNode> nodeWeight,
                                               java.util.function.ToDoubleFunction<ConnectionEdge> edgeWeight) {
        Set<UUID> back = backEdges();
        ArchitectureGraph dag = filterEdges(e -> !back.contains(e.id()));
        List<UUID> order = dag.topologicalOrder().orElseThrow();
        Set<UUID> entries = new HashSet<>(entryPoints().stream().map(ComponentNode::id).toList());
        Map<UUID, Double> best = new HashMap<>();
        Map<UUID, UUID> previous = new HashMap<>();
        for (UUID v : order) {
            if (entries.contains(v)) {
                best.merge(v, nodeWeight.applyAsDouble(node(v)), Math::max);
            }
            if (!best.containsKey(v)) {
                continue;
            }
            for (ConnectionEdge e : dag.out(v)) {
                double candidate = best.get(v) + edgeWeight.applyAsDouble(e) + nodeWeight.applyAsDouble(node(e.targetId()));
                if (candidate > best.getOrDefault(e.targetId(), Double.NEGATIVE_INFINITY)) {
                    best.put(e.targetId(), candidate);
                    previous.put(e.targetId(), v);
                }
            }
        }
        return order.stream().filter(best::containsKey).max(java.util.Comparator.comparingDouble(best::get)).map(end -> {
            List<UUID> path = new ArrayList<>();
            for (UUID v = end; v != null; v = previous.get(v)) {
                path.add(v);
            }
            Collections.reverse(path);
            return new WeightedPath(path, best.get(end));
        });
    }
}
