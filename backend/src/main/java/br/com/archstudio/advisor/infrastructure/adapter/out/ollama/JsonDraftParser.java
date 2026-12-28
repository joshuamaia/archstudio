package br.com.archstudio.advisor.infrastructure.adapter.out.ollama;

import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.DecisionDraft;
import br.com.archstudio.advisor.application.port.out.DraftParser;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.shared.domain.exception.DomainException;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class JsonDraftParser implements DraftParser {

    private final JsonMapper json;

    JsonDraftParser(JsonMapper json) {
        this.json = json;
    }

    @Override
    public DecisionDraft parse(String answer, String model) {
        try {
            int start = answer.indexOf('{');
            int end = answer.lastIndexOf('}');
            JsonNode tree = json.readTree(answer.substring(Math.max(0, start), Math.max(0, end) + 1));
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

    private static DomainException invalid() {
        return DomainException.unavailable("ai-invalid-response", "The model did not return a valid decision draft");
    }
}
