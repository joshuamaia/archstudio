package br.com.archstudio.analysis.infrastructure.adapter.in.web;

import br.com.archstudio.analysis.application.port.in.AnalyseArchitecture;
import br.com.archstudio.analysis.application.port.in.ConfigureRules;
import br.com.archstudio.analysis.application.port.in.ConfigureRules.ConfiguredRule;
import br.com.archstudio.analysis.application.port.in.DescribeFindings;
import br.com.archstudio.analysis.application.port.in.DescribeFindings.DescribedFinding;
import br.com.archstudio.analysis.application.port.in.DescribeFindings.RuleText;
import br.com.archstudio.analysis.domain.model.AnalysisExecution;
import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.GraphMetrics;
import br.com.archstudio.analysis.domain.model.QualityDimension;
import br.com.archstudio.analysis.domain.model.RuleCategory;
import br.com.archstudio.analysis.domain.model.RuleOutcome;
import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.shared.infrastructure.web.SseTasks;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Analysis")
class AnalysisController {

    record AnalysisSummary(UUID id, UUID versionId, Integer versionNumber, Instant createdAt, long durationMs,
                           Map<Severity, Integer> severities) {
    }

    record AnalysisResponse(UUID id, UUID projectId, UUID snapshotId, UUID versionId, Integer versionNumber,
                            Instant createdAt, long durationMs, GraphMetrics metrics, Map<Severity, Integer> severities,
                            List<DescribedFinding> findings, List<RuleOutcome> outcomes) {
    }

    record RuleResponse(String id, RuleCategory category, Severity severity, Set<QualityDimension> dimensions,
                        RuleText text, boolean enabled, Severity severityOverride, Map<String, Double> defaults,
                        Map<String, Double> parameters, long revision) {
    }

    record RuleRequest(boolean enabled, Severity severityOverride, Map<String, Double> parameters, long revision) {
    }

    record Progress(String ruleId, int completed, int total) {
    }

    private final AnalyseArchitecture analysis;
    private final ConfigureRules rules;
    private final DescribeFindings texts;
    private final SseTasks tasks;

    AnalysisController(AnalyseArchitecture analysis, ConfigureRules rules, DescribeFindings texts, SseTasks tasks) {
        this.analysis = analysis;
        this.rules = rules;
        this.texts = texts;
        this.tasks = tasks;
    }

    @PostMapping("/projects/{projectId}/analysis")
    @ResponseStatus(HttpStatus.CREATED)
    AnalysisResponse run(@PathVariable UUID projectId, @RequestParam(required = false) UUID versionId) {
        return toResponse(analysis.run(projectId, versionId, (rule, completed, total) -> { }));
    }

    /** Same analysis, streaming one {@code progress} event per rule and a final {@code result} event. */
    @PostMapping(value = "/projects/{projectId}/analysis/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(@PathVariable UUID projectId, @RequestParam(required = false) UUID versionId) {
        return tasks.start(Duration.ofSeconds(60), channel -> channel.send("result", toResponse(analysis.run(projectId,
                versionId, (rule, completed, total) -> channel.send("progress", new Progress(rule, completed, total))))));
    }

    @GetMapping("/projects/{projectId}/analysis")
    List<AnalysisSummary> history(@PathVariable UUID projectId, @RequestParam(defaultValue = "20") int limit) {
        return analysis.history(projectId, Math.clamp(limit, 1, 100)).stream().map(e -> new AnalysisSummary(e.id(),
                e.versionId(), e.versionNumber(), e.createdAt(), e.durationMs(), severities(e))).toList();
    }

    @GetMapping("/projects/{projectId}/analysis/latest")
    ResponseEntity<AnalysisResponse> latest(@PathVariable UUID projectId) {
        return analysis.latest(projectId).map(this::toResponse).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/projects/{projectId}/analysis/{id}")
    AnalysisResponse get(@PathVariable UUID projectId, @PathVariable UUID id) {
        return toResponse(analysis.get(projectId, id));
    }

    @GetMapping("/analysis-rules")
    List<RuleResponse> rules() {
        return rules.rules().stream().map(this::toResponse).toList();
    }

    @PutMapping("/analysis-rules/{id}")
    RuleResponse configure(@PathVariable String id, @RequestBody RuleRequest request) {
        return toResponse(rules.configure(id, request.enabled(), request.severityOverride(), request.parameters(),
                request.revision()));
    }

    private RuleResponse toResponse(ConfiguredRule r) {
        return new RuleResponse(r.rule().id(), r.rule().category(), r.rule().severity(), r.rule().dimensions(),
                texts.describe(r.rule().id()), r.configuration().enabled(), r.configuration().severityOverride(),
                r.rule().parameters(), r.configuration().parameters(), r.configuration().revision());
    }

    private AnalysisResponse toResponse(AnalysisExecution e) {
        return new AnalysisResponse(e.id(), e.projectId(), e.snapshotId(), e.versionId(), e.versionNumber(),
                e.createdAt(), e.durationMs(), e.report().metrics(), severities(e),
                e.report().findings().stream().map(texts::describe).toList(), e.report().outcomes());
    }

    private static Map<Severity, Integer> severities(AnalysisExecution e) {
        Map<Severity, Integer> count = new EnumMap<>(Severity.class);
        for (Severity s : Severity.values()) {
            count.put(s, 0);
        }
        for (Finding f : e.report().findings()) {
            count.merge(f.severity(), 1, Integer::sum);
        }
        return count;
    }
}
