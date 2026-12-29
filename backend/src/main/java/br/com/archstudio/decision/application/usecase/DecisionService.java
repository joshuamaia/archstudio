package br.com.archstudio.decision.application.usecase;

import br.com.archstudio.decision.application.port.in.ManageDecisions;
import br.com.archstudio.decision.application.port.out.DecisionRepository;
import br.com.archstudio.decision.domain.model.DecisionGovernance;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionRecord.Edition;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.decision.domain.model.ReviewState;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.application.port.Localization;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.service.MarkdownText;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@Transactional
class DecisionService implements ManageDecisions {

    private final DecisionRepository decisions;
    private final ManageProjects projects;
    private final ArchitectureSource source;
    private final ApplicationEventPublisher events;
    private final Localization localization;
    private final Clock clock;

    DecisionService(DecisionRepository decisions, ManageProjects projects, ArchitectureSource source,
                    ApplicationEventPublisher events, Localization localization, Clock clock) {
        this.decisions = decisions;
        this.projects = projects;
        this.source = source;
        this.events = events;
        this.localization = localization;
        this.clock = clock;
    }

    @Override
    public DecisionRecord create(UUID projectId, SaveDecision c, boolean aiSuggested) {
        projects.get(projectId);
        validateReferences(projectId, c.edition());
        return changed(decisions.insert(DecisionRecord.propose(projectId, decisions.nextNumber(projectId), c.edition(),
                aiSuggested, clock.instant())));
    }

    @Override
    public DecisionRecord update(UUID projectId, UUID id, SaveDecision c) {
        validateReferences(projectId, c.edition());
        DecisionRecord current = get(projectId, id);
        DecisionRecord edited = current.edit(c.edition(), c.revision(), clock.instant());
        if (edited.status() == DecisionStatus.ACCEPTED && current.status() != DecisionStatus.ACCEPTED) {
            edited = edited.with(edited.status(), edited.governance().accepted(today(), requirements(projectId)),
                    edited.versionId(), edited.relatedIds(), clock.instant());
        }
        return changed(decisions.update(edited, reason(c.reason())));
    }

    @Override
    public DecisionRecord supersede(UUID projectId, UUID id, UUID replacementId, String reason) {
        DecisionRecord old = get(projectId, id);
        DecisionRecord replacement = get(projectId, replacementId);
        if (id.equals(replacementId) || !old.status().next().contains(DecisionStatus.SUPERSEDED) || old.status() == DecisionStatus.SUPERSEDED) {
            throw DomainException.conflict("invalid-status-transition", "Only decisions in force can be replaced by another one");
        }
        if (replacement.status() != DecisionStatus.ACCEPTED) {
            throw DomainException.conflict("replacement-not-accepted", "Accept the new decision before replacing the old one");
        }
        decisions.update(replacement.with(replacement.status(), replacement.governance(), replacement.versionId(),
                including(replacement.relatedIds(), id), clock.instant()), "");
        DecisionRecord result = decisions.update(old.with(DecisionStatus.SUPERSEDED, old.governance().supersededBy(replacementId),
                old.versionId(), including(old.relatedIds(), replacementId), clock.instant()), reason(reason));
        decisions.changeReviewState(id, ReviewState.UP_TO_DATE);
        return changed(result);
    }

    @Override
    public DecisionRecord confirmReview(UUID projectId, UUID id, UUID versionId, String reason) {
        if (versionId != null) {
            source.read(projectId, versionId);
        }
        DecisionRecord d = get(projectId, id);
        return changed(decisions.update(d.with(d.status(), d.governance().reviewed(today(), requirements(projectId)),
                versionId == null ? d.versionId() : versionId, d.relatedIds(), clock.instant()), reason(reason)));
    }

    @Override
    public void changeReviewState(UUID projectId, UUID id, ReviewState state) {
        get(projectId, id);
        decisions.changeReviewState(id, state);
    }

    private DecisionRecord changed(DecisionRecord decision) {
        events.publishEvent(new DecisionChanged(decision.projectId(), decision.id()));
        return decision;
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private String requirements(UUID projectId) {
        return projects.get(projectId).requirementsHash();
    }

    private static String reason(String text) {
        return text == null ? "" : text.strip();
    }

    private static List<UUID> including(List<UUID> ids, UUID id) {
        return Stream.concat(ids.stream(), Stream.of(id)).distinct().toList();
    }

    private void validateReferences(UUID projectId, Edition e) {
        if (e.versionId() != null) {
            source.read(projectId, e.versionId());
        }
        if (e.relatedIds() != null && !e.relatedIds().isEmpty()) {
            Set<UUID> known = decisions.findByProject(projectId).stream().map(DecisionRecord::id).collect(Collectors.toSet());
            if (!known.containsAll(new HashSet<>(e.relatedIds()))) {
                throw DomainException.invalid("unknown-decision", "A related decision does not exist in this project");
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public DecisionRecord get(UUID projectId, UUID id) {
        return decisions.find(projectId, id).orElseThrow(() -> DomainException.notFound("Decision", id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DecisionRecord> search(UUID projectId, String text, DecisionStatus status) {
        String term = text == null ? "" : text.strip().toLowerCase();
        return decisions.findByProject(projectId).stream().filter(d -> status == null || d.status() == status)
                .filter(d -> term.isEmpty() || (d.title() + " " + d.content()).toLowerCase().contains(term)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Revision> history(UUID projectId, UUID id) {
        return decisions.revisions(get(projectId, id).id());
    }

    @Override
    public void delete(UUID projectId, UUID id) {
        DecisionRecord decision = get(projectId, id);
        if (!decision.status().isDisposable()) {
            throw DomainException.conflict("decision-is-history",
                    "Decisions already accepted are part of the history: deprecate or supersede them instead");
        }
        decisions.delete(id);
    }

    @Override
    @Transactional(readOnly = true)
    public String markdown(UUID projectId, UUID id) {
        DecisionRecord d = get(projectId, id);
        Map<UUID, ComponentNode> components = source.read(projectId, null).componentsById();
        Map<UUID, DecisionRecord> all = decisions.findByProject(projectId).stream()
                .collect(Collectors.toMap(DecisionRecord::id, x -> x));
        StringBuilder md = new StringBuilder("# ADR-%04d: %s\n\n".formatted(d.number(), MarkdownText.escape(d.title())));
        md.append("- %s: %s\n".formatted(t("status"), d.status()));
        DecisionGovernance g = d.governance();
        field(md, "reviewState", d.reviewState().isPending() ? t("review." + d.reviewState()) : "");
        field(md, "owners", MarkdownText.escape(String.join(", ", g.owners())));
        field(md, "decidedOn", g.decidedOn());
        field(md, "lastReviewedOn", g.lastReviewedOn());
        md.append("- %s: %s\n".formatted(t("created"), d.createdAt().atZone(ZoneOffset.UTC).toLocalDate()));
        md.append("- %s: %s\n".formatted(t("updated"), d.updatedAt().atZone(ZoneOffset.UTC).toLocalDate()));
        String names = d.componentIds().stream().map(components::get).filter(java.util.Objects::nonNull)
                .map(c -> MarkdownText.escape(c.name())).collect(Collectors.joining(", "));
        if (!names.isEmpty()) {
            md.append("- %s: %s\n".formatted(t("components"), names));
        }
        String related = d.relatedIds().stream().map(all::get).filter(java.util.Objects::nonNull)
                .map(r -> "ADR-%04d".formatted(r.number())).collect(Collectors.joining(", "));
        if (!related.isEmpty()) {
            md.append("- %s: %s\n".formatted(t("related"), related));
        }
        field(md, "supersededBy", g.supersededById() == null || !all.containsKey(g.supersededById()) ? ""
                : "ADR-%04d".formatted(all.get(g.supersededById()).number()));
        field(md, "links", g.links().stream().filter(l -> l.value() != null).map(l -> MarkdownText.escape(l.value())).distinct()
                .collect(Collectors.joining(", ")));
        var c = d.content();
        section(md, "context", c.context());
        section(md, "problem", c.problem());
        section(md, "requirements", c.requirements());
        section(md, "assumptions", bullets(c.assumptions()));
        section(md, "constraints", bullets(c.constraints()));
        section(md, "alternatives", c.alternatives().stream()
                .map(a -> "- **%s** — %s".formatted(MarkdownText.escape(a.name()), MarkdownText.escape(a.description())))
                .collect(Collectors.joining("\n")));
        section(md, "decision", c.decision());
        section(md, "justification", c.justification());
        section(md, "positive", bullets(c.positiveConsequences()));
        section(md, "negative", bullets(c.negativeConsequences()));
        section(md, "tradeOffs", c.tradeOffs());
        section(md, "evidence", bullets(c.evidence()));
        section(md, "validationCriteria", bullets(c.validationCriteria()));
        section(md, "triggers", bullets(g.triggers().stream().map(x -> describe(x, components)).toList()));
        return md.toString();
    }

    private String describe(ReviewTrigger x, Map<UUID, ComponentNode> components) {
        String target = x.targetId() == null || !components.containsKey(x.targetId()) ? "" : components.get(x.targetId()).name() + ": ";
        String condition = Stream.of(x.subject(), x.operator() == null ? null : x.operator().name(), x.value())
                .filter(java.util.Objects::nonNull).collect(Collectors.joining(" "));
        return "%s%s%s (%s)%s".formatted(target, t("trigger." + x.type()), condition.isEmpty() ? "" : " " + condition,
                x.severity(), x.note().isEmpty() ? "" : " — " + x.note());
    }

    private void field(StringBuilder md, String key, Object value) {
        if (value != null && !value.toString().isEmpty()) {
            md.append("- %s: %s\n".formatted(t(key), value));
        }
    }

    private String t(String key) {
        return localization.text("adr." + key);
    }

    private void section(StringBuilder md, String key, String body) {
        if (!body.isBlank()) {
            md.append("\n## ").append(t(key)).append("\n\n").append(MarkdownText.block(body)).append('\n');
        }
    }

    private static String bullets(List<String> items) {
        return items.stream().map(i -> "- " + MarkdownText.escape(i)).collect(Collectors.joining("\n"));
    }
}
