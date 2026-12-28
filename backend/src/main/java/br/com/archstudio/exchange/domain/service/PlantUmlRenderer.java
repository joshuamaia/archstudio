package br.com.archstudio.exchange.domain.service;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentGroup;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** PlantUML deployment diagram. No remote include is used, so it renders offline. */
public final class PlantUmlRenderer implements DiagramRenderer {

    @Override
    public String render(String title, ArchitectureModel model) {
        Map<UUID, String> ids = new HashMap<>();
        model.components().forEach(c -> ids.put(c.id(), "c" + (ids.size() + 1)));
        StringBuilder out = new StringBuilder("@startuml\ntitle ").append(escape(title)).append("\nleft to right direction\n\n");
        for (ComponentGroup group : model.groups()) {
            out.append("rectangle \"").append(escape(group.name())).append("\" {\n");
            model.components().stream().filter(c -> group.id().equals(c.groupId()))
                    .forEach(c -> out.append("  ").append(node(c, ids)));
            out.append("}\n");
        }
        model.components().stream().filter(c -> c.groupId() == null).forEach(c -> out.append(node(c, ids)));
        out.append('\n');
        for (ConnectionEdge e : model.connections()) {
            out.append(ids.get(e.sourceId())).append(e.async() ? " ..> " : " --> ").append(ids.get(e.targetId()))
                    .append(" : ").append(e.protocol());
            if (!e.label().isBlank()) {
                out.append(' ').append(escape(e.label()));
            }
            out.append('\n');
        }
        return out.append("@enduml\n").toString();
    }

    private static String node(ComponentNode c, Map<UUID, String> ids) {
        String keyword = Traits.isDataStore(c) || Traits.isCache(c) ? "database"
                : Traits.isBroker(c) || Traits.isDeadLetter(c) ? "queue"
                : Traits.isClient(c) ? "actor" : Traits.isExternal(c) ? "cloud" : "component";
        return "%s \"%s\" as %s <<%s>>\n".formatted(keyword, escape(c.name()), ids.get(c.id()), c.type());
    }

    /** One line, without quotes, tags or preprocessor markers. */
    static String escape(String text) {
        return text.replaceAll("\\p{Cntrl}+", " ").replace("\"", "'").replace("<", "‹").replace(">", "›")
                .replace("!", "ǃ").replace("@", "＠").strip();
    }
}
