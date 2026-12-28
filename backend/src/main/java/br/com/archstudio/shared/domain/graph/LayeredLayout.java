package br.com.archstudio.shared.domain.graph;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Left-to-right layered layout: each node is placed one column after its furthest caller. */
public final class LayeredLayout {

    private static final double COLUMN = 260;
    private static final double ROW = 130;

    private LayeredLayout() {
    }

    public static ArchitectureModel apply(ArchitectureModel model) {
        ArchitectureGraph graph = ArchitectureGraph.of(model);
        Set<UUID> back = graph.backEdges();
        ArchitectureGraph dag = graph.filterEdges(e -> !back.contains(e.id()));
        Map<UUID, Integer> layer = new HashMap<>();
        for (UUID id : dag.topologicalOrder().orElseThrow()) {
            layer.putIfAbsent(id, 0);
            for (ConnectionEdge e : dag.out(id)) {
                layer.merge(e.targetId(), layer.get(id) + 1, Math::max);
            }
        }
        Map<Integer, List<ComponentNode>> columns = new TreeMap<>();
        model.components().forEach(c -> columns.computeIfAbsent(layer.get(c.id()), k -> new ArrayList<>()).add(c));
        int tallest = columns.values().stream().mapToInt(List::size).max().orElse(1);
        Map<UUID, ComponentNode> placed = new HashMap<>();
        columns.forEach((column, nodes) -> {
            double offset = (tallest - nodes.size()) * ROW / 2;
            for (int i = 0; i < nodes.size(); i++) {
                ComponentNode c = nodes.get(i);
                placed.put(c.id(), new ComponentNode(c.id(), c.type(), c.category(), c.name(), c.description(),
                        80 + column * COLUMN, 80 + offset + i * ROW, c.groupId(), c.properties()));
            }
        });
        return new ArchitectureModel(model.components().stream().map(c -> placed.get(c.id())).toList(),
                model.connections(), model.groups());
    }
}
