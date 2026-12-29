package br.com.archstudio.advisor.infrastructure.adapter.out.ollama;

import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.DecisionDraft;
import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.TriggerDraft;
import br.com.archstudio.advisor.application.port.out.DraftParser;
import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.decision.domain.model.ReviewTrigger.Operator;
import br.com.archstudio.decision.domain.model.ReviewTrigger.Type;
import br.com.archstudio.shared.domain.exception.DomainException;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
class JsonDraftParser implements DraftParser {

    private final JsonMapper json;

    JsonDraftParser(JsonMapper json) {
        this.json = json;
    }

    @Override
    public DecisionDraft parse(String answer, String model) {
        try {
            JsonNode tree = tree(answer);
            String title = tree.path("title").asString("").strip();
            if (title.isEmpty()) {
                throw invalid();
            }
            return new DecisionDraft(title.substring(0, Math.min(160, title.length())),
                    json.treeToValue(tree, DecisionRecord.Content.class), model);
        } catch (JacksonException | StringIndexOutOfBoundsException e) {
            throw invalid();
        }
    }

    private JsonNode tree(String answer) {
        return json.readTree(answer.substring(Math.max(0, answer.indexOf('{')), Math.max(0, answer.lastIndexOf('}')) + 1));
    }

    @Override
    public TriggerDraft parseTriggers(String answer, Map<String, UUID> components, String model) {
        JsonNode items;
        try {
            items = tree(answer).path("triggers");
        } catch (JacksonException | StringIndexOutOfBoundsException e) {
            throw invalid();
        }
        if (!items.isArray()) {
            throw invalid();
        }
        List<ReviewTrigger> valid = new ArrayList<>();
        for (JsonNode item : items) {
            try {
                valid.add(trigger(item, components));
            } catch (DomainException | IllegalArgumentException e) {
                continue; // Counted below: the user is told how many suggestions were refused.
            }
        }
        return new TriggerDraft(valid, items.size() - valid.size(), model);
    }

    /** The domain validates the rest. A suggestion is never strict: only a person says what contradicts a decision. */
    private static ReviewTrigger trigger(JsonNode item, Map<String, UUID> components) {
        Type type = Type.valueOf(item.path("type").asString(""));
        String operator = item.path("operator").asString("");
        boolean metric = type.isMetric();
        String value = item.path("value").asString("").strip();
        return new ReviewTrigger(null, type, component(item, "component", components),
                type == Type.INDICATOR ? item.path("indicator").asString("") : null,
                type == Type.SIMULATION ? component(item, "failingComponent", components) : null,
                metric && !operator.isEmpty() ? Operator.valueOf(operator) : null,
                metric ? value : null, Severity.valueOf(item.path("severity").asString("MEDIUM")), false,
                shorten(item.path("reason").asString("")));
    }

    private static UUID component(JsonNode item, String field, Map<String, UUID> components) {
        String code = item.path(field).asString("").replaceAll("[\\[\\]\\s]", "");
        if (code.isEmpty()) {
            return null;
        }
        UUID id = components.get(code);
        if (id == null) {
            throw new IllegalArgumentException("Unknown component " + code);
        }
        return id;
    }

    private static String shorten(String text) {
        return text.substring(0, Math.min(1000, text.length()));
    }

    private static DomainException invalid() {
        return DomainException.unavailable("ai-invalid-response", "The model did not return a valid draft");
    }
}
