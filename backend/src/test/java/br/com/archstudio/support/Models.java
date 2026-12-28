package br.com.archstudio.support;

import br.com.archstudio.catalog.infrastructure.adapter.out.library.YamlBuiltInLibrary;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentCategory;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Protocol;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Fluent builder of small architectures. Identifiers derive from the names, so tests can refer to them. */
public final class Models {

    public static final YamlBuiltInLibrary LIBRARY = new YamlBuiltInLibrary();
    private static final Map<String, ComponentCategory> CATEGORIES = LIBRARY.components().stream()
            .collect(Collectors.toMap(c -> c.type(), c -> c.category()));

    private final Map<String, ComponentNode> nodes = new LinkedHashMap<>();
    private final List<ConnectionEdge> edges = new ArrayList<>();

    public static Models model() {
        return new Models();
    }

    public static UUID id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    public static ArchitectureModel template(String id) {
        return LIBRARY.templates().stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow().model();
    }

    public Models add(String name, String type, Object... properties) {
        nodes.put(name, new ComponentNode(id(name), type, CATEGORIES.getOrDefault(type, ComponentCategory.CUSTOM), name, "",
                nodes.size() * 200d, 0, null, map(properties)));
        return this;
    }

    public Models link(String source, String target, Protocol protocol, Object... properties) {
        edges.add(new ConnectionEdge(id(source + ">" + target + protocol), id(source), id(target), protocol,
                protocol.asyncByNature(), "", map(properties)));
        return this;
    }

    public ArchitectureModel build() {
        return new ArchitectureModel(List.copyOf(nodes.values()), edges, List.of());
    }

    public static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
