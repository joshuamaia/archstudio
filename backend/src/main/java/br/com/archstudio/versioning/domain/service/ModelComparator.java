package br.com.archstudio.versioning.domain.service;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.versioning.domain.model.ModelDiff;
import br.com.archstudio.versioning.domain.model.ModelDiff.Modified;
import br.com.archstudio.versioning.domain.model.ModelDiff.PropertyChange;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Compares two models by component and connection identity. */
public final class ModelComparator {

    private ModelComparator() {
    }

    public static ModelDiff compare(ArchitectureModel before, ArchitectureModel after) {
        Map<UUID, ComponentNode> oldNodes = before.componentsById();
        Map<UUID, ComponentNode> newNodes = after.componentsById();
        Map<UUID, ConnectionEdge> oldEdges = index(before.connections());
        Map<UUID, ConnectionEdge> newEdges = index(after.connections());

        List<Modified> components = after.components().stream().filter(c -> oldNodes.containsKey(c.id()))
                .map(c -> new Modified(c.id(), c.name(), changes(oldNodes.get(c.id()), c)))
                .filter(m -> !m.changes().isEmpty()).toList();
        List<Modified> connections = after.connections().stream().filter(e -> oldEdges.containsKey(e.id()))
                .map(e -> new Modified(e.id(), title(e, newNodes), changes(oldEdges.get(e.id()), e, oldNodes, newNodes)))
                .filter(m -> !m.changes().isEmpty()).toList();
        int common = (int) after.components().stream().filter(c -> oldNodes.containsKey(c.id())).count()
                + (int) after.connections().stream().filter(e -> oldEdges.containsKey(e.id())).count();
        return new ModelDiff(
                after.components().stream().filter(c -> !oldNodes.containsKey(c.id())).toList(),
                before.components().stream().filter(c -> !newNodes.containsKey(c.id())).toList(), components,
                after.connections().stream().filter(e -> !oldEdges.containsKey(e.id())).toList(),
                before.connections().stream().filter(e -> !newEdges.containsKey(e.id())).toList(), connections,
                common - components.size() - connections.size());
    }

    private static Map<UUID, ConnectionEdge> index(List<ConnectionEdge> edges) {
        return edges.stream().collect(Collectors.toMap(ConnectionEdge::id, Function.identity()));
    }

    private static String title(ConnectionEdge e, Map<UUID, ComponentNode> nodes) {
        return nodes.get(e.sourceId()).name() + " → " + nodes.get(e.targetId()).name();
    }

    private static List<PropertyChange> changes(ComponentNode a, ComponentNode b) {
        List<PropertyChange> changes = new ArrayList<>();
        add(changes, "name", a.name(), b.name());
        add(changes, "type", a.type(), b.type());
        add(changes, "description", a.description(), b.description());
        properties(changes, a.properties(), b.properties());
        return changes;
    }

    private static List<PropertyChange> changes(ConnectionEdge a, ConnectionEdge b, Map<UUID, ComponentNode> before,
                                                Map<UUID, ComponentNode> after) {
        List<PropertyChange> changes = new ArrayList<>();
        if (!a.sourceId().equals(b.sourceId())) {
            add(changes, "source", before.get(a.sourceId()).name(), after.get(b.sourceId()).name());
        }
        if (!a.targetId().equals(b.targetId())) {
            add(changes, "target", before.get(a.targetId()).name(), after.get(b.targetId()).name());
        }
        add(changes, "protocol", a.protocol().name(), b.protocol().name());
        add(changes, "async", a.async(), b.async());
        add(changes, "label", a.label(), b.label());
        properties(changes, a.properties(), b.properties());
        return changes;
    }

    private static void properties(List<PropertyChange> changes, Map<String, Object> a, Map<String, Object> b) {
        TreeSet<String> keys = new TreeSet<>(a.keySet());
        keys.addAll(b.keySet());
        keys.forEach(k -> add(changes, k, a.get(k), b.get(k)));
    }

    private static void add(List<PropertyChange> changes, String property, Object before, Object after) {
        if (!same(before, after)) {
            changes.add(new PropertyChange(property, before, after));
        }
    }

    /** 2 and 2.0 are the same value even though JSON may read them as different types. */
    private static boolean same(Object a, Object b) {
        if (a instanceof Number x && b instanceof Number y) {
            return new BigDecimal(x.toString()).compareTo(new BigDecimal(y.toString())) == 0;
        }
        return java.util.Objects.equals(a, b);
    }
}
