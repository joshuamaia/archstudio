package br.com.archstudio.advisor.domain.service;

import br.com.archstudio.advisor.domain.model.AdvisorContext;
import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Compacts an architecture into a bounded text. Components are ranked by relevance (mentioned in the question, involved
 * in findings, highly connected), so when the budget ends only the least relevant ones are left out.
 */
public final class ContextBuilder {

    private static final Set<String> RELEVANT = Set.of("replicas", "capacityRps", "throughputRps", "latencyMs",
            "timeoutMs", "retry", "retryAttempts", "circuitBreaker", "fallback", "authentication", "encrypted",
            "criticality", "recoveryStrategy", "backup", "cache", "cacheHitRatio", "autoscaling", "consumerRate",
            "idempotent", "technology", "callsPerRequest", "encryptionAtRest", "rateLimiting", "availability",
            "maxReplicas", "loadBalancing", "healthCheck", "backpressure", "bulkhead", "backoffMs", "backoffJitter",
            "deadLetterQueue", "zone", "region", "provider", "environment", "boundedContext", "businessFlow");

    private ContextBuilder() {
    }

    /** @param sections additional facts, already ordered by importance: title -> lines */
    public static AdvisorContext build(ArchitectureModel model, Set<UUID> componentsWithFindings, String question,
                                       Map<String, List<String>> sections, int maxCharacters) {
        ArchitectureGraph graph = ArchitectureGraph.of(model);
        String normalizedQuestion = normalize(question);
        List<ComponentNode> ranked = model.components().stream().sorted(Comparator
                .comparing((ComponentNode c) -> !mentions(normalizedQuestion, normalize(c.name())))
                .thenComparing(c -> !componentsWithFindings.contains(c.id()))
                .thenComparing(c -> -graph.degree(c.id()))
                .thenComparing(ComponentNode::name)).toList();

        Map<UUID, String> codes = new LinkedHashMap<>();
        Map<String, String> references = new LinkedHashMap<>();
        StringBuilder text = new StringBuilder("COMPONENTS (code | name | type | properties)\n");
        // Findings and scores matter more than the long tail of components, so part of the budget is reserved.
        int componentBudget = (int) (maxCharacters * 0.45);
        for (ComponentNode c : ranked) {
            String code = "C" + (codes.size() + 1);
            String line = "%s | %s | %s | %s\n".formatted(code, clean(c.name(), 80), c.type(), properties(c.properties()));
            if (text.length() + line.length() > componentBudget) {
                break;
            }
            codes.put(c.id(), code);
            references.put(code, c.name());
            text.append(line);
        }
        boolean truncated = codes.size() < ranked.size();
        text.append("\nCONNECTIONS (source -> target | protocol | properties)\n");
        int connectionBudget = (int) (maxCharacters * 0.65);
        for (ConnectionEdge e : model.connections()) {
            if (!codes.containsKey(e.sourceId()) || !codes.containsKey(e.targetId())) {
                continue;
            }
            String line = "%s -> %s | %s%s | %s\n".formatted(codes.get(e.sourceId()), codes.get(e.targetId()), e.protocol(),
                    e.async() ? " async" : "", properties(e.properties()));
            if (text.length() + line.length() > connectionBudget) {
                truncated = true;
                break;
            }
            text.append(line);
        }
        for (Map.Entry<String, List<String>> section : sections.entrySet()) {
            StringBuilder block = new StringBuilder("\n").append(section.getKey()).append('\n');
            for (String raw : section.getValue()) {
                String line = "- " + clean(raw, 400) + "\n";
                if (text.length() + block.length() + line.length() > maxCharacters) {
                    truncated = true;
                    break;
                }
                block.append(line);
            }
            text.append(block);
        }
        if (truncated) {
            text.append("\nNOTE: the context was reduced; some details are not listed.\n");
        }
        Map<String, UUID> ids = new LinkedHashMap<>();
        codes.forEach((id, code) -> ids.put(code, id));
        return new AdvisorContext(text.toString(), references, ids, truncated);
    }

    private static String properties(Map<String, Object> properties) {
        return properties.entrySet().stream().filter(e -> RELEVANT.contains(e.getKey()))
                .map(e -> e.getKey() + "=" + clean(String.valueOf(e.getValue()), 60)).collect(Collectors.joining(", "));
    }

    /** One line of plain text that cannot close or imitate the delimiters around untrusted data. */
    static String clean(String text, int max) {
        String line = text.replaceAll("\\p{Cntrl}+", " ").replace('<', '(').replace('>', ')').strip();
        return line.length() <= max ? line : line.substring(0, max) + "...";
    }

    /** Whole words only: "Service 1" is not mentioned by "Service 15". */
    private static boolean mentions(String question, String name) {
        return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(name) + "(?![\\p{L}\\p{N}])").matcher(question).find();
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
