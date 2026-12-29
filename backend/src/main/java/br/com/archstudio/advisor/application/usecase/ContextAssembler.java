package br.com.archstudio.advisor.application.usecase;

import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.Focus;
import br.com.archstudio.advisor.domain.model.AdvisorContext;
import br.com.archstudio.advisor.domain.service.ContextBuilder;
import br.com.archstudio.analysis.application.port.in.AnalyseArchitecture;
import br.com.archstudio.analysis.application.port.in.DescribeFindings;
import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.capacity.application.port.in.PlanCapacity;
import br.com.archstudio.decision.application.port.in.ManageDecisions;
import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.project.domain.model.Project;
import br.com.archstudio.scoring.application.port.in.ScoreArchitecture;
import br.com.archstudio.scoring.domain.model.ArchitectureScore;
import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Gathers deterministic results so that the model explains facts instead of guessing them. */
@Component
class ContextAssembler {

    private static final int MAX_FINDINGS = 14;

    private final ManageProjects projects;
    private final ArchitectureSource source;
    private final AnalyseArchitecture analysis;
    private final DescribeFindings findings;
    private final ScoreArchitecture scoring;
    private final SimulateArchitecture simulations;
    private final PlanCapacity capacity;
    private final ManageDecisions decisions;
    private final FocusDescriber focused;

    ContextAssembler(ManageProjects projects, ArchitectureSource source, AnalyseArchitecture analysis,
                     DescribeFindings findings, ScoreArchitecture scoring, SimulateArchitecture simulations,
                     PlanCapacity capacity, ManageDecisions decisions, FocusDescriber focused) {
        this.projects = projects;
        this.source = source;
        this.analysis = analysis;
        this.findings = findings;
        this.scoring = scoring;
        this.simulations = simulations;
        this.capacity = capacity;
        this.decisions = decisions;
        this.focused = focused;
    }

    @Transactional(readOnly = true)
    public AdvisorContext assemble(UUID projectId, String question, Focus focus, int maxCharacters) {
        Project project = projects.get(projectId);
        ArchitectureModel model = source.read(projectId, null);
        if (model.hasNoComponents()) {
            throw DomainException.invalid("empty-architecture", "Add components before asking the advisor");
        }
        AnalysisReport report = analysis.evaluate(model);
        var problems = report.findings().stream().filter(f -> f.status() != FindingStatus.INSUFFICIENT_INFORMATION).toList();
        Map<String, List<String>> sections = new LinkedHashMap<>();
        sections.put("PROJECT", List.of("name: " + project.name(), "description: " + project.description(),
                "requirements: " + (project.requirements().isBlank() ? "not informed" : project.requirements())));
        Set<UUID> involved = problems.stream().flatMap(x -> x.componentIds().stream()).collect(Collectors.toCollection(HashSet::new));
        focused.describe(projectId, focus, model, sections, involved);
        sections.put("RULE ENGINE FINDINGS (deterministic)", problems.stream().limit(MAX_FINDINGS).map(findings::describe)
                .map(f -> "%s %s %s: %s".formatted(f.severity(), f.ruleId(), f.name(), f.message())).toList());

        ArchitectureScore score = scoring.score(report);
        List<String> scores = new ArrayList<>(List.of("overall %.1f of 100, coverage %.0f%% (heuristic)"
                .formatted(score.overall(), score.coverage())));
        score.dimensions().stream().filter(d -> d.score() != null)
                .forEach(d -> scores.add("%s %.1f".formatted(d.dimension(), d.score())));
        sections.put("SCORE (deterministic)", scores);

        capacity.list(projectId).stream().findFirst().ifPresent(plan -> sections.put("CAPACITY ESTIMATE (deterministic)",
                List.of("plan '%s': %.1f req/s at entry, sustainable up to %s req/s, bottleneck %s".formatted(plan.name(),
                        plan.result().entryRps(), plan.result().maxSustainableRps(),
                        model.component(plan.result().bottleneckId() == null ? new UUID(0, 0) : plan.result().bottleneckId())
                                .map(c -> c.name()).orElse("not identified")))));
        var recent = simulations.history(projectId, 3).stream().filter(s -> s.summary() != null).toList();
        if (!recent.isEmpty()) {
            sections.put("SIMULATIONS (simulation)", recent.stream().map(s ->
                    "'%s': availability %.2f%%, peak error %.0f%%, peak latency %.0f ms, %d components affected".formatted(
                            s.name(), s.summary().availability(), s.summary().peakErrorRate() * 100,
                            s.summary().peakLatencyMs(), s.summary().affectedComponents())).toList());
        }
        var adrs = decisions.search(projectId, null, null);
        if (!adrs.isEmpty()) {
            sections.put("DECISIONS (recorded)", adrs.stream().limit(8).map(d -> "ADR-%04d %s: %s. %s".formatted(d.number(), d.status(),
                    d.title(), d.content().decision())).toList());
        }
        return ContextBuilder.build(model, involved, question, sections, maxCharacters);
    }
}
