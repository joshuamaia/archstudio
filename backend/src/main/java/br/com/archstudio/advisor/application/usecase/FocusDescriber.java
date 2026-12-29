package br.com.archstudio.advisor.application.usecase;

import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.Focus;
import br.com.archstudio.decision.application.port.in.ManageDecisions;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.governance.application.port.in.GovernDecisions;
import br.com.archstudio.governance.domain.model.DriftReport;
import br.com.archstudio.governance.domain.model.Evidence;
import br.com.archstudio.governance.domain.model.ReviewAlert;
import br.com.archstudio.resilience.application.port.in.StudyResilience;
import br.com.archstudio.resilience.application.port.in.StudyResilience.Side;
import br.com.archstudio.resilience.domain.model.BlastRadius;
import br.com.archstudio.resilience.domain.model.ResilienceIndicators;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Turns the stored results that a question is about into facts, each one labelled with its origin. */
@Component
class FocusDescriber {

    private static final int MAX_LINES = 10;

    private final StudyResilience resilience;
    private final GovernDecisions governance;
    private final ManageDecisions decisions;

    FocusDescriber(StudyResilience resilience, GovernDecisions governance, ManageDecisions decisions) {
        this.resilience = resilience;
        this.governance = governance;
        this.decisions = decisions;
    }

    /** Adds to {@code sections} and marks in {@code involved} the components that deserve space in the context. */
    void describe(UUID projectId, Focus focus, ArchitectureModel model, Map<String, List<String>> sections, Set<UUID> involved) {
        if (focus.simulationId() != null) {
            BlastRadius impact = resilience.impact(projectId, focus.simulationId());
            sections.put("RESULT IN FOCUS (simulation)", impact(impact));
            involved.addAll(impact.levels().keySet());
        }
        if (focus.comparisonId() != null) {
            var comparison = resilience.comparison(projectId, focus.comparisonId());
            sections.put("COMPARISON IN FOCUS, SIDE A (simulation)", side(comparison.left()));
            sections.put("COMPARISON IN FOCUS, SIDE B (simulation)", side(comparison.right()));
        }
        if (focus.decisionId() != null) {
            DecisionRecord decision = decisions.get(projectId, focus.decisionId());
            sections.put("DECISION IN FOCUS (recorded)", decision(decision, model));
            involved.addAll(decision.componentIds());
            List<String> alerts = governance.alerts(projectId, decision.id(), true).stream().limit(MAX_LINES).map(FocusDescriber::alert).toList();
            if (!alerts.isEmpty()) {
                sections.put("ALERTS OF THE DECISION IN FOCUS (deterministic)", alerts);
            }
            List<String> evidence = governance.evidence(projectId, decision.id()).stream().limit(MAX_LINES)
                    .map(e -> "%s: %s".formatted(e.outcome(), evidence(e.evidence()))).toList();
            if (!evidence.isEmpty()) {
                sections.put("EVIDENCE ABOUT THE DECISION IN FOCUS (simulation)", evidence);
            }
        }
        if (focus.governance()) {
            governance(projectId, sections);
        }
        if (!focus.equals(Focus.NONE)) {
            sections.put("RESILIENCE INDICATORS (deterministic, 0 to 100)", List.of(indicators(resilience.indicators(model))));
        }
    }

    private void governance(UUID projectId, Map<String, List<String>> sections) {
        DriftReport drift = governance.drift(projectId, null);
        List<String> lines = new ArrayList<>(List.of("drift score %.0f of 100 against %s".formatted(drift.score(),
                drift.referenceVersion() == null ? "no published version" : "version " + drift.referenceVersion())));
        drift.decisions().stream().limit(MAX_LINES).forEach(d -> lines.add("ADR-%04d %s: %d linked elements changed, %d conditions true"
                .formatted(d.number(), d.title(), d.changedIds().size(), d.hits().size())));
        sections.put("ARCHITECTURE DRIFT (deterministic)", lines);
        List<String> alerts = governance.alerts(projectId, null, true).stream().limit(MAX_LINES).map(FocusDescriber::alert).toList();
        if (!alerts.isEmpty()) {
            sections.put("OPEN ALERTS (deterministic)", alerts);
        }
    }

    private static List<String> impact(BlastRadius impact) {
        List<String> lines = new ArrayList<>();
        lines.add("failure started at: " + names(impact.originIds(), impact));
        lines.add("directly affected: " + names(impact.directIds(), impact));
        lines.add("indirectly affected: " + names(impact.indirectIds(), impact));
        lines.add("%.0f%% of the runtime components were impacted".formatted(impact.impactedShare()));
        impact.flows().forEach(f -> lines.add("flow '%s': %s".formatted(f.name(), f.level())));
        impact.protections().stream().limit(MAX_LINES).forEach(p -> lines.add("mechanism %s at %s: %s".formatted(p.pattern(),
                impact.names().getOrDefault(p.targetId(), "a connection"), p.acted() ? "acted in this run" : "present, no action recorded")));
        impact.risks().forEach(r -> lines.add("residual risk %s: %s%s".formatted(r.type(), names(r.componentIds(), impact),
                r.value() == null ? "" : " (%.0f)".formatted(r.value()))));
        impact.recommendations().stream().limit(MAX_LINES).forEach(r -> lines.add("rule-based recommendation %d: %s at %s because %s"
                .formatted(r.priority(), r.policy().pattern(), impact.names().getOrDefault(r.policy().targetId(), "a connection"), r.reason())));
        return lines;
    }

    private static List<String> side(Side side) {
        List<String> lines = new ArrayList<>();
        lines.add("architecture: %s%s, %d mechanisms applied virtually".formatted(
                side.versionNumber() == null ? "working copy" : "version " + side.versionNumber(),
                side.variant().withoutMechanisms() ? " without its mechanisms" : "", side.variant().policies().size()));
        lines.add("simulated availability %.2f%%, peak error %.0f%%".formatted(side.summary().availability(), side.summary().peakErrorRate() * 100));
        lines.add(indicators(side.indicators()));
        lines.addAll(impact(side.impact()));
        return lines;
    }

    private static String indicators(ResilienceIndicators i) {
        return ("resilience %.0f, fault tolerance %.0f, redundancy %.0f, recovery %.0f (higher is better); dependency risk %.0f, "
                + "blast radius %.0f, cascading risk %.0f (lower is better)").formatted(i.resilience(), i.faultTolerance(), i.redundancy(),
                i.recoveryReadiness(), i.dependencyRisk(), i.blastRadius(), i.cascadingRisk());
    }

    private static List<String> decision(DecisionRecord d, ArchitectureModel model) {
        List<String> lines = new ArrayList<>();
        lines.add("ADR-%04d %s, status %s, review %s".formatted(d.number(), d.title(), d.status(), d.reviewState()));
        lines.add("context: " + d.content().context());
        lines.add("decision: " + d.content().decision());
        lines.add("justification: " + d.content().justification());
        d.content().assumptions().forEach(a -> lines.add("assumption: " + a));
        d.content().constraints().forEach(c -> lines.add("constraint: " + c));
        d.content().alternatives().forEach(a -> lines.add("alternative considered: " + a.name() + ". " + a.description()));
        lines.add("linked components: " + d.componentIds().stream().flatMap(id -> model.component(id).stream())
                .map(c -> c.name()).collect(Collectors.joining(", ")));
        d.governance().triggers().stream().map(FocusDescriber::trigger).forEach(lines::add);
        return lines;
    }

    private static String trigger(ReviewTrigger t) {
        return "existing trigger: " + t.type() + (t.subject() == null ? "" : " " + t.subject())
                + (t.operator() == null ? "" : " " + t.operator()) + (t.value() == null ? "" : " " + t.value());
    }

    private static String alert(ReviewAlert a) {
        return "%s %s %s: %s".formatted(a.severity(), a.triggerType(), a.classification(), evidence(a.evidence()));
    }

    private static String evidence(Evidence e) {
        return "expected %s, observed %s, at %s".formatted(e.expected(), e.observed(), String.join(", ", e.names().values()));
    }

    private static String names(Collection<UUID> ids, BlastRadius impact) {
        return ids.isEmpty() ? "none" : ids.stream().map(id -> impact.names().getOrDefault(id, "?")).collect(Collectors.joining(", "));
    }
}
