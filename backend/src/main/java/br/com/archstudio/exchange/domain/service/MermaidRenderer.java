package br.com.archstudio.exchange.domain.service;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentGroup;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Mermaid flowchart. Dotted arrows are asynchronous connections. */
public final class MermaidRenderer implements DiagramRenderer {

    @Override
    public String render(String title, ArchitectureModel model) {
        Map<UUID, String> ids = new HashMap<>();
        model.components().forEach(c -> ids.put(c.id(), "c" + (ids.size() + 1)));
        StringBuilder out = new StringBuilder("---\ntitle: \"").append(escape(title)).append("\"\n---\nflowchart LR\n");
        int g = 1;
        for (ComponentGroup group : model.groups()) {
            out.append("  subgraph g").append(g++).append("[\"").append(escape(group.name())).append("\"]\n");
            model.components().stream().filter(c -> group.id().equals(c.groupId()))
                    .forEach(c -> out.append("  ").append(node(c, ids)));
            out.append("  end\n");
        }
        model.components().stream().filter(c -> c.groupId() == null).forEach(c -> out.append(node(c, ids)));
        for (ConnectionEdge e : model.connections()) {
            out.append("  ").append(ids.get(e.sourceId())).append(e.async() ? " -. \"" : " -- \"").append(label(e))
                    .append(e.async() ? "\" .-> " : "\" --> ").append(ids.get(e.targetId())).append('\n');
        }
        return out.toString();
    }

    private static String node(ComponentNode c, Map<UUID, String> ids) {
        String text = "\"" + escape(c.name()) + "\"";
        String shape;
        if (Traits.isDataStore(c) || Traits.isCache(c)) {
            shape = "[(" + text + ")]";
        } else if (Traits.isBroker(c) || Traits.isDeadLetter(c)) {
            shape = "[[" + text + "]]";
        } else if (Traits.isClient(c)) {
            shape = "([" + text + "])";
        } else {
            shape = "[" + text + "]";
        }
        return "  " + ids.get(c.id()) + shape + "\n";
    }

    private static String label(ConnectionEdge e) {
        return escape(e.label().isBlank() ? e.protocol().name() : e.protocol() + ": " + e.label());
    }

    /** Inside quoted text Mermaid only needs entity codes for quotes, angle brackets and the entity marker itself. */
    static String escape(String text) {
        return text.replaceAll("\\p{Cntrl}+", " ").replace("#", "#35;").replace("\"", "#quot;").replace("<", "#lt;")
                .replace(">", "#gt;").strip();
    }
}
