package br.com.archstudio.advisor.application.port.in;

import br.com.archstudio.advisor.application.port.out.ArchitectureAdvisorPort.LocalModel;
import br.com.archstudio.advisor.domain.model.AdvisorOptions;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.ReviewTrigger;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface AdviseArchitecture {

    interface AnswerListener {
        void started(UUID conversationId, Map<String, String> references, boolean contextTruncated);

        void token(String text);

        boolean cancelled();
    }

    /**
     * What the question is about, besides the architecture. Its stored results are sent first, labelled by origin.
     *
     * @param governance true to include drift, alerts and conflicts between decisions
     */
    record Focus(UUID simulationId, UUID comparisonId, UUID decisionId, boolean governance) {
        public static final Focus NONE = new Focus(null, null, null, false);
    }

    Answer ask(UUID projectId, UUID conversationId, String question, Focus focus, AnswerListener listener);

    /** Draft for the user to review. Nothing is stored. */
    DecisionDraft suggestDecision(UUID projectId, String topic, AnswerListener listener);

    /** Review triggers for an existing decision. Nothing is stored: the user picks what to add. */
    TriggerDraft suggestTriggers(UUID projectId, UUID decisionId, AnswerListener listener);

    List<Conversation> conversations(UUID projectId);

    List<Message> messages(UUID projectId, UUID conversationId);

    void deleteConversation(UUID projectId, UUID conversationId);

    Message setSaved(UUID projectId, UUID messageId, boolean saved);

    List<Message> savedMessages(UUID projectId);

    Status status();

    List<LocalModel> models();

    AdvisorOptions changeOptions(AdvisorOptions options);

    TestResult test();

    record Conversation(UUID id, UUID projectId, String title, Instant createdAt, Instant updatedAt) {
    }

    record Message(UUID id, UUID conversationId, boolean user, String content, boolean saved, boolean complete,
                   String model, Integer promptTokens, Integer completionTokens, Long durationMs, Instant createdAt) {
    }

    /** @param invalidReferences component codes that the model invented; the user is warned about them */
    record Answer(Message message, Set<String> referencedComponents, Set<String> invalidReferences) {
    }

    record DecisionDraft(String title, DecisionRecord.Content content, String model) {
    }

    /** @param discarded suggestions that the validation refused, for example about a component that does not exist */
    record TriggerDraft(List<ReviewTrigger> triggers, int discarded, String model) {
    }

    enum Availability { DISABLED_BY_ADMIN, DISABLED_BY_USER, UNREACHABLE, MODEL_MISSING, READY }

    record Status(Availability availability, AdvisorOptions options, Long lastResponseMs, Integer lastPromptTokens,
                  Integer lastCompletionTokens, long inferences, long failures, boolean busy) {
    }

    record TestResult(String answer, long durationMs, Integer completionTokens) {
    }
}
