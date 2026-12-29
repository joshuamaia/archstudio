package br.com.archstudio.advisor.infrastructure.adapter.in.web;

import br.com.archstudio.advisor.application.port.in.AdviseArchitecture;
import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.AnswerListener;
import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.Conversation;
import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.Focus;
import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.Message;
import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.Status;
import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.TestResult;
import br.com.archstudio.advisor.application.port.out.ArchitectureAdvisorPort.LocalModel;
import br.com.archstudio.advisor.domain.model.AdvisorOptions;
import br.com.archstudio.shared.infrastructure.web.SseTasks;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "AI advisor")
class AdvisorController {

    record AskRequest(UUID conversationId, @NotBlank @Size(max = 2000) String question, Focus focus) {
    }

    record DraftRequest(@NotBlank @Size(max = 500) String topic) {
    }

    record SavedRequest(boolean value) {
    }

    record Started(UUID conversationId, Map<String, String> references, boolean contextTruncated) {
    }

    record Token(String text) {
    }

    private final AdviseArchitecture advisor;
    private final SseTasks tasks;

    AdvisorController(AdviseArchitecture advisor, SseTasks tasks) {
        this.advisor = advisor;
        this.tasks = tasks;
    }

    /** Streams {@code started}, many {@code token} and one {@code completed} event, or {@code error}. */
    @PostMapping(value = "/projects/{projectId}/advisor", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter ask(@PathVariable UUID projectId, @Valid @RequestBody AskRequest request) {
        return tasks.start(timeout(), channel -> channel.send("completed",
                advisor.ask(projectId, request.conversationId(), request.question().strip(),
                        request.focus() == null ? Focus.NONE : request.focus(), listener(channel))));
    }

    @PostMapping(value = "/projects/{projectId}/advisor/decision-draft", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter draft(@PathVariable UUID projectId, @Valid @RequestBody DraftRequest request) {
        return tasks.start(timeout(), channel -> channel.send("completed",
                advisor.suggestDecision(projectId, request.topic().strip(), listener(channel))));
    }

    @PostMapping(value = "/projects/{projectId}/advisor/trigger-draft/{decisionId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter triggers(@PathVariable UUID projectId, @PathVariable UUID decisionId) {
        return tasks.start(timeout(), channel -> channel.send("completed",
                advisor.suggestTriggers(projectId, decisionId, listener(channel))));
    }

    private static Duration timeout() {
        return Duration.ofMinutes(16); // Above the largest inference timeout, which is enforced by the adapter.
    }

    private static AnswerListener listener(SseTasks.Channel channel) {
        return new AnswerListener() {
            @Override
            public void started(UUID conversationId, Map<String, String> references, boolean truncated) {
                channel.send("started", new Started(conversationId, references, truncated));
            }

            @Override
            public void token(String text) {
                channel.send("token", new Token(text));
            }

            @Override
            public boolean cancelled() {
                return channel.cancelled();
            }
        };
    }

    @GetMapping("/projects/{projectId}/advisor/conversations")
    List<Conversation> conversations(@PathVariable UUID projectId) {
        return advisor.conversations(projectId);
    }

    @GetMapping("/projects/{projectId}/advisor/conversations/{id}")
    List<Message> messages(@PathVariable UUID projectId, @PathVariable UUID id) {
        return advisor.messages(projectId, id);
    }

    @DeleteMapping("/projects/{projectId}/advisor/conversations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteConversation(@PathVariable UUID projectId, @PathVariable UUID id) {
        advisor.deleteConversation(projectId, id);
    }

    @GetMapping("/projects/{projectId}/advisor/saved")
    List<Message> saved(@PathVariable UUID projectId) {
        return advisor.savedMessages(projectId);
    }

    @PutMapping("/projects/{projectId}/advisor/messages/{id}/saved")
    Message save(@PathVariable UUID projectId, @PathVariable UUID id, @RequestBody SavedRequest request) {
        return advisor.setSaved(projectId, id, request.value());
    }

    @GetMapping("/ai/status")
    Status status() {
        return advisor.status();
    }

    @GetMapping("/ai/models")
    List<LocalModel> models() {
        return advisor.models();
    }

    @PostMapping("/ai/test")
    TestResult test() {
        return advisor.test();
    }

    @PutMapping("/settings/ai")
    AdvisorOptions changeOptions(@RequestBody AdvisorOptions options) {
        return advisor.changeOptions(options);
    }
}
