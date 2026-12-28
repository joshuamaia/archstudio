package br.com.archstudio.catalog.infrastructure.adapter.out.library;

import br.com.archstudio.catalog.application.port.out.BuiltInLibrary;
import br.com.archstudio.catalog.domain.model.ArchitectureTemplate;
import br.com.archstudio.catalog.domain.model.ArchitectureTemplate.Guide;
import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.catalog.domain.model.PropertyDefinition;
import br.com.archstudio.shared.domain.graph.LayeredLayout;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentCategory;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Protocol;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** Reads the compact YAML files in {@code resources/library}. Invalid references fail at startup, not at use. */
@Component
@SuppressWarnings("unchecked")
public class YamlBuiltInLibrary implements BuiltInLibrary {

    private final List<PropertyDefinition> properties = new ArrayList<>();
    private final List<ComponentTemplate> components = new ArrayList<>();
    private final List<ArchitectureTemplate> templates = new ArrayList<>();

    public YamlBuiltInLibrary() {
        Map<String, Object> catalog = read("library/components.yaml");
        ((Map<String, Map<String, List<Object>>>) catalog.get("properties")).forEach((group, entries) ->
                entries.forEach((key, spec) -> properties.add(property(group, key, spec))));
        Map<String, List<String>> keys = (Map<String, List<String>>) catalog.get("keys");
        ((Map<String, Map<String, List<Object>>>) catalog.get("components")).forEach((category, types) ->
                types.forEach((type, spec) -> components.add(component(type, category, spec, keys))));

        Map<String, ComponentCategory> categories = new LinkedHashMap<>();
        components.forEach(c -> categories.put(c.type(), c.category()));
        for (String file : List.of("library/templates.yaml", "library/antipatterns.yaml")) {
            ((Map<String, Map<String, Object>>) read(file).get("templates")).forEach((id, spec) ->
                    templates.add(template(id, templates.size(), file.contains("antipatterns"), spec, categories)));
        }
    }

    @Override
    public List<ComponentTemplate> components() {
        return components;
    }

    @Override
    public List<PropertyDefinition> properties() {
        return properties;
    }

    @Override
    public List<ArchitectureTemplate> templates() {
        return templates;
    }

    private static PropertyDefinition property(String group, String key, List<Object> spec) {
        PropertyDefinition.Kind kind = PropertyDefinition.Kind.valueOf((String) spec.getFirst());
        boolean select = kind == PropertyDefinition.Kind.SELECT;
        return new PropertyDefinition(key, group, kind, !select && spec.size() > 1 ? (String) spec.get(1) : null,
                !select && spec.size() > 2 ? ((Number) spec.get(2)).doubleValue() : null,
                !select && spec.size() > 3 ? ((Number) spec.get(3)).doubleValue() : null,
                select ? spec.stream().skip(1).map(String::valueOf).toList() : List.of());
    }

    private ComponentTemplate component(String type, String category, List<Object> spec, Map<String, List<String>> keys) {
        Map<String, Object> defaults = spec.size() > 4 ? (Map<String, Object>) spec.get(4) : Map.of();
        List<String> allKeys = Stream.of(keys.get("COMMON"), keys.get(category)).flatMap(List::stream).distinct().toList();
        return new ComponentTemplate(type, ComponentCategory.valueOf(category), (String) spec.get(0),
                (String) spec.get(1), (String) spec.get(2), (String) spec.get(3), defaults, allKeys, false,
                components.size(), 0);
    }

    private static ArchitectureTemplate template(String id, int position, boolean antipattern, Map<String, Object> spec,
                                                 Map<String, ComponentCategory> categories) {
        Map<String, UUID> ids = new LinkedHashMap<>();
        List<ComponentNode> nodes = new ArrayList<>();
        ((Map<String, List<Object>>) spec.get("components")).forEach((key, c) -> {
            String type = (String) c.getFirst();
            if (!categories.containsKey(type)) {
                throw new IllegalStateException("Unknown component type %s in template %s".formatted(type, id));
            }
            ids.put(key, stableId(id, key));
            nodes.add(new ComponentNode(ids.get(key), type, categories.get(type), (String) c.get(1), "", 0, 0, null,
                    c.size() > 2 ? (Map<String, Object>) c.get(2) : Map.of()));
        });
        List<ConnectionEdge> edges = new ArrayList<>();
        for (List<Object> e : (List<List<Object>>) spec.get("connections")) {
            UUID source = ids.get((String) e.get(0));
            UUID target = ids.get((String) e.get(1));
            if (source == null || target == null) {
                throw new IllegalStateException("Broken connection %s in template %s".formatted(e, id));
            }
            Protocol protocol = Protocol.valueOf((String) e.get(2));
            edges.add(new ConnectionEdge(stableId(id, e.get(0) + ">" + e.get(1) + protocol), source, target, protocol,
                    protocol.asyncByNature(), "", e.size() > 3 ? (Map<String, Object>) e.get(3) : Map.of()));
        }
        Map<String, Guide> guides = new LinkedHashMap<>();
        for (String language : List.of("en", "pt")) {
            guides.put(language, guide((Map<String, Object>) spec.get(language)));
        }
        return new ArchitectureTemplate(id, position, antipattern, guides,
                LayeredLayout.apply(new ArchitectureModel(nodes, edges, List.of())));
    }

    private static Guide guide(Map<String, Object> g) {
        return new Guide((String) g.get("name"), (String) g.get("description"), list(g, "requirements"),
                list(g, "advantages"), list(g, "disadvantages"), list(g, "tradeOffs"), list(g, "recommended"),
                list(g, "notRecommended"));
    }

    private static List<String> list(Map<String, Object> source, String key) {
        return ((List<Object>) source.get(key)).stream().map(String::valueOf).toList();
    }

    private static UUID stableId(String template, String key) {
        return UUID.nameUUIDFromBytes((template + "/" + key).getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, Object> read(String path) {
        LoaderOptions options = new LoaderOptions();
        options.setMaxAliasesForCollections(500);
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new Yaml(new SafeConstructor(options)).load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
