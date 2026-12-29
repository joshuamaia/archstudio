package br.com.archstudio.demo;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.catalog.application.port.out.BuiltInLibrary;
import br.com.archstudio.decision.domain.model.DecisionGovernance;
import br.com.archstudio.decision.domain.model.DecisionLink;
import br.com.archstudio.decision.domain.model.DecisionRecord.Alternative;
import br.com.archstudio.decision.domain.model.DecisionRecord.Content;
import br.com.archstudio.decision.domain.model.DecisionRecord.Edition;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.shared.domain.graph.LayeredLayout;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentCategory;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.simulation.domain.model.FaultType;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationConfig.Fault;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Reads {@code library/scenarios.yaml}. Each call to {@link #build} returns a scenario with new identifiers. */
@Component
@SuppressWarnings("unchecked")
public class ScenarioLibrary {

    /** @param hint suggested next step, shown before the project is created */
    public record Summary(String id, String name, String description, String hint) {
    }

    /** @param evolved null when the scenario does not change after its first version */
    public record Scenario(Summary summary, ArchitectureModel model, List<Edition> decisions, String evolutionName,
                           ArchitectureModel evolved, String simulationName, SimulationConfig simulation) {
    }

    private final Map<String, Map<String, Object>> scenarios;
    private final Map<String, ComponentCategory> categories;

    public ScenarioLibrary(BuiltInLibrary library) {
        this.categories = library.components().stream().collect(Collectors.toMap(c -> c.type(), c -> c.category()));
        LoaderOptions options = new LoaderOptions();
        options.setMaxAliasesForCollections(500);
        try (InputStream in = new ClassPathResource("library/scenarios.yaml").getInputStream()) {
            Map<String, Object> file = new Yaml(new SafeConstructor(options)).load(in);
            this.scenarios = (Map<String, Map<String, Object>>) file.get("scenarios");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** @param language {@code en} or {@code pt} */
    public List<Summary> list(String language) {
        return scenarios.keySet().stream().map(id -> summary(id, language)).toList();
    }

    private Summary summary(String id, String language) {
        Map<String, String> texts = (Map<String, String>) scenarios.get(id).get(language);
        return new Summary(id, texts.get("name"), texts.get("description"), texts.get("try"));
    }

    public boolean contains(String id) {
        return scenarios.containsKey(id);
    }

    public Scenario build(String id, String language, LocalDate today) {
        Map<String, Object> spec = scenarios.get(id);
        Map<String, UUID> ids = new LinkedHashMap<>();
        List<ComponentNode> nodes = nodes(spec, ids);
        List<ConnectionEdge> edges = edges(spec, ids);
        ArchitectureModel model = LayeredLayout.apply(new ArchitectureModel(nodes, edges, List.of()));

        Map<String, Object> evolution = (Map<String, Object>) spec.get("evolution");
        ArchitectureModel evolved = evolution == null ? null : evolve(model, evolution, ids);
        Map<String, Object> simulation = (Map<String, Object>) spec.get("simulation");
        List<Edition> decisions = ((List<Map<String, Object>>) spec.get("decisions")).stream()
                .map(d -> decision(d, language, ids, today)).toList();
        return new Scenario(summary(id, language), model, decisions, evolution == null ? null : text(evolution, "name", language),
                evolved, text(simulation, "name", language), config(simulation, ids));
    }

    private List<ComponentNode> nodes(Map<String, Object> spec, Map<String, UUID> ids) {
        List<ComponentNode> nodes = new ArrayList<>();
        ((Map<String, List<Object>>) spec.get("components")).forEach((key, c) -> {
            ids.put(key, UUID.randomUUID());
            nodes.add(new ComponentNode(ids.get(key), (String) c.get(0), categories.get((String) c.get(0)), (String) c.get(1), "", 0, 0,
                    null, c.size() > 2 ? (Map<String, Object>) c.get(2) : Map.of()));
        });
        return nodes;
    }

    private static List<ConnectionEdge> edges(Map<String, Object> spec, Map<String, UUID> ids) {
        return ((List<List<Object>>) spec.get("connections")).stream().map(e -> {
            Protocol protocol = Protocol.valueOf((String) e.get(2));
            return new ConnectionEdge(UUID.randomUUID(), id(ids, e.get(0)), id(ids, e.get(1)), protocol, protocol.asyncByNature(), "",
                    e.size() > 3 ? (Map<String, Object>) e.get(3) : Map.of());
        }).toList();
    }

    private static UUID id(Map<String, UUID> ids, Object key) {
        UUID id = ids.get((String) key);
        if (id == null) {
            throw new IllegalStateException("Unknown component in a demonstration scenario: " + key);
        }
        return id;
    }

    private ArchitectureModel evolve(ArchitectureModel model, Map<String, Object> evolution, Map<String, UUID> ids) {
        List<ComponentNode> added = nodes(evolution, ids);
        Map<UUID, Map<String, Object>> changes = new HashMap<>();
        ((Map<String, Map<String, Object>>) evolution.get("set")).forEach((key, values) -> changes.put(id(ids, key), values));
        List<ComponentNode> nodes = new ArrayList<>(model.components().stream().map(c -> {
            Map<String, Object> properties = new HashMap<>(c.properties());
            properties.putAll(changes.getOrDefault(c.id(), Map.of()));
            return new ComponentNode(c.id(), c.type(), c.category(), c.name(), c.description(), c.x(), c.y(), null, properties);
        }).toList());
        nodes.addAll(added);
        List<ConnectionEdge> edges = new ArrayList<>(model.connections());
        edges.addAll(edges(evolution, ids));
        return LayeredLayout.apply(new ArchitectureModel(nodes, edges, List.of()));
    }

    private static Edition decision(Map<String, Object> d, String language, Map<String, UUID> ids, LocalDate today) {
        Content content = new Content(text(d, "context", language), text(d, "problem", language), "",
                list(d, "alternatives", language).stream().map(a -> new Alternative(a.split(":")[0].strip(),
                        a.contains(":") ? a.substring(a.indexOf(':') + 1).strip() : "")).toList(),
                text(d, "decision", language), text(d, "justification", language), list(d, "positive", language),
                list(d, "negative", language), text(d, "tradeOffs", language), list(d, "assumptions", language),
                list(d, "constraints", language), List.of(), list(d, "validation", language));
        List<DecisionLink> links = ((List<List<String>>) d.getOrDefault("links", List.of())).stream()
                .map(l -> new DecisionLink(DecisionLink.Type.valueOf(l.get(0)), null, l.get(1))).toList();
        List<ReviewTrigger> triggers = ((List<Map<String, Object>>) d.getOrDefault("triggers", List.of())).stream()
                .map(t -> trigger(t, language, ids, today)).toList();
        return new Edition(text(d, "title", language), DecisionStatus.PROPOSED, content,
                ((List<String>) d.get("components")).stream().map(k -> id(ids, k)).toList(), List.of(), null,
                new DecisionGovernance((List<String>) d.get("owners"), null, null, links, triggers, null, null));
    }

    private static ReviewTrigger trigger(Map<String, Object> t, String language, Map<String, UUID> ids, LocalDate today) {
        String value = t.get("value") == null ? null : t.get("value").toString();
        if (value != null && value.matches("\\+\\d+d")) {
            value = today.plusDays(Long.parseLong(value.substring(1, value.length() - 1))).toString();
        }
        return new ReviewTrigger(null, ReviewTrigger.Type.valueOf((String) t.get("type")),
                t.containsKey("target") ? id(ids, t.get("target")) : null, (String) t.get("subject"),
                t.containsKey("condition") ? id(ids, t.get("condition")) : null,
                t.containsKey("operator") ? ReviewTrigger.Operator.valueOf((String) t.get("operator")) : null, value,
                Severity.valueOf((String) t.get("severity")), Boolean.TRUE.equals(t.get("strict")), text(t, "note", language));
    }

    private static SimulationConfig config(Map<String, Object> s, Map<String, UUID> ids) {
        List<Fault> faults = ((List<Map<String, Object>>) s.get("faults")).stream()
                .map(f -> new Fault(FaultType.valueOf((String) f.get("type")), f.containsKey("target") ? id(ids, f.get("target")) : null,
                        number(f, "at"), number(f, "for"), f.containsKey("magnitude") ? ((Number) f.get("magnitude")).doubleValue() : 0,
                        null, (String) f.get("location"))).toList();
        return new SimulationConfig(60, number(s, "rps"), 42, 0, null, true, true, true, faults, true);
    }

    private static int number(Map<String, Object> source, String key) {
        return ((Number) source.get(key)).intValue();
    }

    private static String text(Map<String, Object> source, String key, String language) {
        return source.get(key) instanceof Map<?, ?> texts ? (String) texts.get(language) : "";
    }

    private static List<String> list(Map<String, Object> source, String key, String language) {
        return source.get(key) instanceof Map<?, ?> texts ? (List<String>) texts.get(language) : List.of();
    }
}
