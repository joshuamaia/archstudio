package br.com.archstudio.decision.application.usecase;

import br.com.archstudio.decision.application.port.in.ManageDecisions;
import br.com.archstudio.decision.application.port.out.DecisionRepository;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.application.port.Localization;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.service.MarkdownText;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional
class DecisionService implements ManageDecisions {

    private final DecisionRepository decisions;
    private final ManageProjects projects;
    private final ArchitectureSource source;
    private final Localization localization;
    private final Clock clock;

    DecisionService(DecisionRepository decisions, ManageProjects projects, ArchitectureSource source,
                    Localization localization, Clock clock) {
        this.decisions = decisions;
        this.projects = projects;
        this.source = source;
        this.localization = localization;
        this.clock = clock;
    }

    @Override
    public DecisionRecord create(UUID projectId, SaveDecision c, boolean aiSuggested) {
        projects.get(projectId);
        validateReferences(projectId, c);
        return decisions.insert(DecisionRecord.propose(projectId, decisions.nextNumber(projectId), c.title(), c.content(),
                c.componentIds(), c.relatedIds(), c.versionId(), aiSuggested, clock.instant()));
    }

    @Override
    public DecisionRecord update(UUID projectId, UUID id, SaveDecision c) {
        validateReferences(projectId, c);
        return decisions.update(get(projectId, id).edit(c.title(), c.status(), c.content(), c.componentIds(),
                c.relatedIds(), c.versionId(), c.revision(), clock.instant()));
    }

    private void validateReferences(UUID projectId, SaveDecision c) {
        if (c.versionId() != null) {
            source.read(projectId, c.versionId());
        }
        if (c.relatedIds() != null && !c.relatedIds().isEmpty()) {
            Set<UUID> known = decisions.findByProject(projectId).stream().map(DecisionRecord::id).collect(Collectors.toSet());
            if (!known.containsAll(new HashSet<>(c.relatedIds()))) {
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
        if (decision.status() != DecisionStatus.PROPOSED && decision.status() != DecisionStatus.REJECTED) {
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
        var c = d.content();
        section(md, "context", c.context());
        section(md, "problem", c.problem());
        section(md, "requirements", c.requirements());
        section(md, "alternatives", c.alternatives().stream()
                .map(a -> "- **%s** — %s".formatted(MarkdownText.escape(a.name()), MarkdownText.escape(a.description())))
                .collect(Collectors.joining("\n")));
        section(md, "decision", c.decision());
        section(md, "justification", c.justification());
        section(md, "positive", bullets(c.positiveConsequences()));
        section(md, "negative", bullets(c.negativeConsequences()));
        section(md, "tradeOffs", c.tradeOffs());
        return md.toString();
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
