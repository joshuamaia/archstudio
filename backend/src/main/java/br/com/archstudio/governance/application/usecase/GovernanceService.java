package br.com.archstudio.governance.application.usecase;

import br.com.archstudio.analysis.application.port.in.AnalyseArchitecture;
import br.com.archstudio.analysis.application.port.in.DescribeFindings;
import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.decision.application.port.in.ManageDecisions;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.decision.domain.model.ReviewState;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.governance.application.port.in.GovernDecisions;
import br.com.archstudio.governance.application.port.out.GovernanceRepository;
import br.com.archstudio.governance.domain.model.DecisionEvidence;
import br.com.archstudio.governance.domain.model.DecisionEvidence.Outcome;
import br.com.archstudio.governance.domain.model.DriftReport;
import br.com.archstudio.governance.domain.model.DriftReport.AffectedDecision;
import br.com.archstudio.governance.domain.model.GovernanceAssessment;
import br.com.archstudio.governance.domain.model.GovernanceEvent;
import br.com.archstudio.governance.domain.model.GovernanceMetrics;
import br.com.archstudio.governance.domain.model.Hit;
import br.com.archstudio.governance.domain.model.ReviewAlert;
import br.com.archstudio.governance.domain.model.ReviewAlert.Classification;
import br.com.archstudio.governance.domain.model.ReviewAlert.Resolution;
import br.com.archstudio.governance.domain.model.ReviewAlert.Source;
import br.com.archstudio.governance.domain.service.ArchitectureState;
import br.com.archstudio.governance.domain.service.ConflictDetector;
import br.com.archstudio.governance.domain.service.GovernanceScorer;
import br.com.archstudio.governance.domain.service.LinkResolver;
import br.com.archstudio.governance.domain.service.SimulationJudge;
import br.com.archstudio.governance.domain.service.TriggerEvaluator;
import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.project.domain.model.Project;
import br.com.archstudio.resilience.application.port.in.StudyResilience;
import br.com.archstudio.resilience.domain.model.BlastRadius;
import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.Traits;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.SimulationCompleted;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.SimulationExecution;
import br.com.archstudio.versioning.application.port.in.ManageVersions;
import br.com.archstudio.versioning.domain.model.ArchitectureVersion;
import br.com.archstudio.versioning.domain.model.ModelDiff;
import br.com.archstudio.versioning.domain.service.ModelComparator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@Transactional
class GovernanceService implements GovernDecisions {

    private static final Logger LOG = LoggerFactory.getLogger(GovernanceService.class);
    private static final int HISTORY = 180;
    static final int OLD_REVIEW_DAYS = 180;

    private final GovernanceRepository repository;
    private final ManageDecisions decisions;
    private final ManageVersions versions;
    private final ManageProjects projects;
    private final ArchitectureSource source;
    private final StudyResilience resilience;
    private final AnalyseArchitecture analysis;
    private final DescribeFindings findings;
    private final Clock clock;

    GovernanceService(GovernanceRepository repository, ManageDecisions decisions, ManageVersions versions,
                      ManageProjects projects, ArchitectureSource source, StudyResilience resilience,
                      AnalyseArchitecture analysis, DescribeFindings findings, Clock clock) {
        this.repository = repository;
        this.decisions = decisions;
        this.versions = versions;
        this.projects = projects;
        this.source = source;
        this.resilience = resilience;
        this.analysis = analysis;
        this.findings = findings;
        this.clock = clock;
    }

    /** Everything an evaluation reads. Versions are immutable, so each one is loaded at most once. */
    private final class Review {
        final Project project;
        final List<DecisionRecord> all;
        final List<ArchitectureVersion> published;
        final ArchitectureState current;
        final Map<UUID, ArchitectureState> states = new HashMap<>();
        final Map<UUID, List<Hit>> hits = new LinkedHashMap<>();

        Review(UUID projectId) {
            project = projects.get(projectId);
            all = decisions.search(projectId, null, null);
            published = versions.history(projectId).stream().sorted(Comparator.comparingInt(ArchitectureVersion::number)).toList();
            current = ArchitectureState.of(source.read(projectId, null), null);
        }

        List<DecisionRecord> accepted() {
            return all.stream().filter(d -> d.status() == DecisionStatus.ACCEPTED).toList();
        }

        /** Declared version, or the one that was current when the decision was written, or the first one after it. */
        ArchitectureVersion reference(DecisionRecord d) {
            return published.stream().filter(v -> v.id().equals(d.versionId())).findFirst()
                    .or(() -> published.stream().filter(v -> !v.createdAt().isAfter(d.createdAt())).reduce((a, b) -> b))
                    .or(() -> published.stream().findFirst()).orElse(null);
        }

        ArchitectureState state(ArchitectureVersion v) {
            return v == null ? null : states.computeIfAbsent(v.id(),
                    id -> ArchitectureState.of(source.read(project.id(), id), v.number()));
        }

        List<Hit> hits(DecisionRecord d) {
            return hits.computeIfAbsent(d.id(), id -> TriggerEvaluator.evaluate(d, state(reference(d)), current,
                    project.requirementsHash(), today()));
        }

        /** The oldest version that a decision in force still refers to. */
        ArchitectureVersion projectReference() {
            return accepted().stream().map(this::reference).filter(java.util.Objects::nonNull)
                    .min(Comparator.comparingInt(ArchitectureVersion::number))
                    .orElse(published.isEmpty() ? null : published.getLast());
        }

        double drift(List<ReviewAlert> open) {
            ArchitectureVersion v = projectReference();
            return GovernanceScorer.drift(v == null ? null : ModelComparator.compare(state(v).model(), current.model()), accepted(), open);
        }
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    // ------------------------------------------------------------ evaluation

    @Override
    public GovernanceMetrics evaluate(UUID projectId, Source origin) {
        repository.lock(projectId);
        Review review = new Review(projectId);
        Map<UUID, List<ReviewAlert>> known = repository.alerts(projectId).stream().collect(Collectors.groupingBy(ReviewAlert::decisionId));
        for (DecisionRecord d : review.all) {
            boolean inForce = d.status() == DecisionStatus.ACCEPTED;
            List<ReviewAlert> alerts = known.getOrDefault(d.id(), List.of());
            if (inForce || alerts.stream().anyMatch(a -> a.status().isOpen())) {
                reconcile(d, inForce ? review.hits(d) : List.of(), alerts, origin, inForce);
            }
        }
        return assess(projectId, origin);
    }

    /** Raises what is new, refreshes what is still true and clears what stopped being true. */
    private void reconcile(DecisionRecord d, List<Hit> hits, List<ReviewAlert> known, Source origin, boolean inForce) {
        Instant now = clock.instant();
        Map<String, ReviewAlert> open = known.stream().filter(a -> a.status().isOpen())
                .collect(Collectors.toMap(ReviewAlert::fingerprint, a -> a));
        for (Hit hit : hits) {
            ReviewAlert existing = open.remove(hit.fingerprint());
            if (existing != null) {
                if (!existing.evidence().equals(hit.evidence()) || existing.severity() != hit.severity()
                        || existing.classification() != hit.classification()) {
                    repository.save(existing.seenAgain(hit, now));
                }
            } else if (known.stream().noneMatch(a -> a.answers(hit))) {
                raise(d, hit, origin, now);
            }
        }
        // Only another simulation can contradict what a simulation showed.
        open.values().stream().filter(a -> !inForce || a.triggerType() != ReviewTrigger.Type.SIMULATION || isTriggerGone(d, a))
                .forEach(a -> clear(a, now));
        refreshState(d);
    }

    private static boolean isTriggerGone(DecisionRecord d, ReviewAlert a) {
        return d.governance().triggers().stream().noneMatch(t -> t.id().equals(a.triggerId()));
    }

    private ReviewAlert raise(DecisionRecord d, Hit hit, Source origin, Instant now) {
        ReviewAlert alert = repository.save(ReviewAlert.raise(d.projectId(), d.id(), hit, origin, now));
        audit(d, alert.id(), GovernanceEvent.Type.ALERT_RAISED, "");
        LOG.atInfo().addKeyValue("project", d.projectId()).addKeyValue("decision", d.number()).addKeyValue("trigger", hit.type())
                .addKeyValue("classification", hit.classification()).addKeyValue("source", origin).log("Decision flagged for review");
        return alert;
    }

    private void clear(ReviewAlert alert, Instant now) {
        repository.save(alert.cleared(now));
        repository.add(GovernanceEvent.of(alert.projectId(), alert.decisionId(), alert.id(), GovernanceEvent.Type.ALERT_CLEARED, "", now));
    }

    private void refreshState(DecisionRecord d) {
        List<ReviewAlert> open = open(d.projectId()).stream().filter(a -> a.decisionId().equals(d.id())).toList();
        List<ReviewAlert> unattended = open.stream().filter(a -> a.status() == ReviewAlert.Status.OPEN).toList();
        ReviewState state;
        if (unattended.stream().anyMatch(a -> a.classification() == Classification.INCOMPATIBLE)) {
            state = ReviewState.POTENTIAL_CONFLICT;
        } else if (!unattended.isEmpty()) {
            state = ReviewState.REVIEW_REQUIRED;
        } else {
            state = !open.isEmpty() || d.reviewState() == ReviewState.UNDER_REVIEW ? ReviewState.UNDER_REVIEW : ReviewState.UP_TO_DATE;
        }
        if (state != d.reviewState()) {
            decisions.changeReviewState(d.projectId(), d.id(), state);
        }
    }

    private List<ReviewAlert> open(UUID projectId) {
        return repository.alerts(projectId).stream().filter(a -> a.status().isOpen()).toList();
    }

    private GovernanceMetrics assess(UUID projectId, Source origin) {
        Review review = new Review(projectId);
        List<ReviewAlert> open = open(projectId);
        GovernanceMetrics metrics = GovernanceScorer.metrics(review.all, review.current, open, review.drift(open));
        if (!review.current.model().hasNoComponents()) {
            repository.record(new GovernanceAssessment(UUID.randomUUID(), projectId,
                    review.published.isEmpty() ? 0 : review.published.getLast().number(), origin, metrics, clock.instant()));
        }
        return metrics;
    }

    private void audit(DecisionRecord d, UUID alertId, GovernanceEvent.Type type, String note) {
        repository.add(GovernanceEvent.of(d.projectId(), d.id(), alertId, type, note, clock.instant()));
    }

    // ------------------------------------------------------------ simulations as evidence

    @Override
    public List<DecisionEvidence> judge(SimulationCompleted simulation) {
        SimulationExecution run = simulation.execution();
        List<DecisionRecord> promising = decisions.search(run.projectId(), null, DecisionStatus.ACCEPTED).stream()
                .filter(d -> d.governance().triggers().stream().anyMatch(t -> t.type() == ReviewTrigger.Type.SIMULATION)).toList();
        if (promising.isEmpty() || run.summary() == null) {
            return List.of();
        }
        repository.lock(run.projectId());
        BlastRadius impact = resilience.impact(run.projectId(), run.id());
        List<DecisionEvidence> result = new ArrayList<>();
        for (DecisionRecord d : promising) {
            for (ReviewTrigger t : d.governance().triggers()) {
                SimulationJudge.judge(t, impact, run.id(), run.name(), run.versionNumber()).ifPresent(v -> {
                    DecisionEvidence evidence = new DecisionEvidence(UUID.randomUUID(), d.projectId(), d.id(), t.id(), run.id(),
                            v.outcome(), v.hit().evidence(), clock.instant());
                    repository.add(evidence);
                    result.add(evidence);
                    apply(d, v, clock.instant());
                });
            }
            refreshState(decisions.get(d.projectId(), d.id()));
        }
        if (!result.isEmpty()) {
            assess(run.projectId(), Source.SIMULATION);
        }
        return result;
    }

    private void apply(DecisionRecord d, SimulationJudge.Verdict verdict, Instant now) {
        List<ReviewAlert> same = repository.alerts(d.projectId()).stream()
                .filter(a -> a.decisionId().equals(d.id()) && a.fingerprint().equals(verdict.hit().fingerprint())).toList();
        ReviewAlert open = same.stream().filter(a -> a.status().isOpen()).findFirst().orElse(null);
        if (verdict.outcome() == Outcome.VIOLATED) {
            audit(d, null, GovernanceEvent.Type.SIMULATION_VIOLATED, verdict.hit().evidence().simulationName());
            if (open != null) {
                repository.save(open.seenAgain(verdict.hit(), now));
            } else if (same.stream().noneMatch(a -> a.answers(verdict.hit()))) {
                raise(d, verdict.hit(), Source.SIMULATION, now);
            }
        } else if (verdict.outcome() == Outcome.CONFIRMED) {
            audit(d, null, GovernanceEvent.Type.SIMULATION_CONFIRMED, verdict.hit().evidence().simulationName());
            if (open != null) {
                clear(open, now);
            }
        }
    }

    // ------------------------------------------------------------ reviews

    @Override
    public ReviewAlert acknowledge(UUID projectId, UUID alertId) {
        ReviewAlert alert = repository.save(alert(projectId, alertId).acknowledged(clock.instant()));
        DecisionRecord d = decisions.get(projectId, alert.decisionId());
        audit(d, alertId, GovernanceEvent.Type.ALERT_ACKNOWLEDGED, "");
        refreshState(d);
        return alert;
    }

    @Override
    public ReviewAlert close(UUID projectId, UUID alertId, Resolution resolution, String note) {
        ReviewAlert alert = repository.save(alert(projectId, alertId).closed(resolution, text(note), clock.instant()));
        DecisionRecord d = decisions.get(projectId, alert.decisionId());
        audit(d, alertId, GovernanceEvent.Type.ALERT_CLOSED, resolution + (text(note).isEmpty() ? "" : ": " + text(note)));
        refreshState(d);
        assess(projectId, Source.MANUAL);
        return alert;
    }

    @Override
    public DecisionRecord startReview(UUID projectId, UUID decisionId, String note) {
        DecisionRecord d = inForce(projectId, decisionId);
        open(projectId).stream().filter(a -> a.decisionId().equals(decisionId) && a.status() == ReviewAlert.Status.OPEN)
                .forEach(a -> repository.save(a.acknowledged(clock.instant())));
        audit(d, null, GovernanceEvent.Type.REVIEW_STARTED, text(note));
        decisions.changeReviewState(projectId, decisionId, ReviewState.UNDER_REVIEW);
        return decisions.get(projectId, decisionId);
    }

    @Override
    public DecisionRecord completeReview(UUID projectId, UUID decisionId, Resolution resolution, UUID versionId, String note) {
        DecisionRecord d = inForce(projectId, decisionId);
        open(projectId).stream().filter(a -> a.decisionId().equals(decisionId))
                .forEach(a -> repository.save(a.closed(resolution, text(note), clock.instant())));
        UUID reference = versionId != null ? versionId : versions.history(projectId).stream()
                .max(Comparator.comparingInt(ArchitectureVersion::number)).map(ArchitectureVersion::id).orElse(null);
        decisions.confirmReview(projectId, decisionId, reference, text(note));
        audit(d, null, GovernanceEvent.Type.REVIEW_COMPLETED, resolution + (text(note).isEmpty() ? "" : ": " + text(note)));
        decisions.changeReviewState(projectId, decisionId, ReviewState.UP_TO_DATE);
        assess(projectId, Source.MANUAL);
        return decisions.get(projectId, decisionId);
    }

    private DecisionRecord inForce(UUID projectId, UUID decisionId) {
        DecisionRecord d = decisions.get(projectId, decisionId);
        if (d.status() != DecisionStatus.ACCEPTED) {
            throw DomainException.conflict("decision-not-accepted", "Only accepted decisions are reviewed");
        }
        return d;
    }

    private ReviewAlert alert(UUID projectId, UUID id) {
        return repository.alert(projectId, id).orElseThrow(() -> DomainException.notFound("Alert", id));
    }

    private static String text(String note) {
        return note == null ? "" : note.strip();
    }

    // ------------------------------------------------------------ queries

    @Override
    @Transactional(readOnly = true)
    public Panel panel(UUID projectId) {
        Review review = new Review(projectId);
        List<ReviewAlert> open = open(projectId);
        return new Panel(GovernanceScorer.metrics(review.all, review.current, open, review.drift(open)), open,
                repository.assessments(projectId, HISTORY));
    }

    @Override
    @Transactional(readOnly = true)
    public DriftReport drift(UUID projectId, UUID versionId) {
        Review review = new Review(projectId);
        ArchitectureVersion reference = versionId == null ? review.projectReference() : versions.get(projectId, versionId);
        ArchitectureState before = review.state(reference);
        ModelDiff diff = ModelComparator.compare(before == null ? review.current.model() : before.model(), review.current.model());
        Set<UUID> changed = changedIds(diff);
        Set<UUID> explained = new LinkedHashSet<>();
        List<AffectedDecision> affected = new ArrayList<>();
        for (DecisionRecord d : review.accepted()) {
            Set<UUID> linked = new LinkedHashSet<>(LinkResolver.components(d, review.current.model()));
            linked.addAll(LinkResolver.connections(d, review.current.model()));
            if (before != null) {
                linked.addAll(LinkResolver.components(d, before.model()));
                // A new or removed connection touches the decision through its ends.
                Stream.concat(diff.addedConnections().stream(), diff.removedConnections().stream())
                        .filter(e -> linked.contains(e.sourceId()) && linked.contains(e.targetId())).forEach(e -> linked.add(e.id()));
            }
            linked.retainAll(changed);
            explained.addAll(linked);
            List<Hit> hits = review.hits(d);
            hits.forEach(h -> {
                explained.addAll(h.evidence().componentIds());
                explained.addAll(h.evidence().connectionIds());
            });
            if (!linked.isEmpty() || !hits.isEmpty()) {
                affected.add(new AffectedDecision(d.id(), d.number(), d.title(), List.copyOf(linked), hits));
            }
        }
        return new DriftReport(reference == null ? null : reference.id(), reference == null ? null : reference.number(), diff,
                review.drift(open(projectId)), affected, changed.stream().filter(id -> !explained.contains(id)).toList(),
                names(before == null ? null : before.model(), review.current.model()));
    }

    private static Set<UUID> changedIds(ModelDiff diff) {
        Set<UUID> ids = new LinkedHashSet<>();
        diff.addedComponents().forEach(c -> ids.add(c.id()));
        diff.removedComponents().forEach(c -> ids.add(c.id()));
        diff.modifiedComponents().forEach(m -> ids.add(m.id()));
        diff.addedConnections().forEach(e -> ids.add(e.id()));
        diff.removedConnections().forEach(e -> ids.add(e.id()));
        diff.modifiedConnections().forEach(m -> ids.add(m.id()));
        return ids;
    }

    private static Map<UUID, String> names(ArchitectureModel... models) {
        Map<UUID, String> names = new LinkedHashMap<>();
        for (ArchitectureModel m : models) {
            if (m != null) {
                m.components().forEach(c -> names.put(c.id(), c.name()));
                m.connections().forEach(e -> names.put(e.id(), names.get(e.sourceId()) + " → " + names.get(e.targetId())));
            }
        }
        return names;
    }

    @Override
    @Transactional(readOnly = true)
    public Matrix matrix(UUID projectId) {
        Review review = new Review(projectId);
        ArchitectureModel model = review.current.model();
        List<Finding> risks = analysis.evaluate(model).findings().stream()
                .filter(f -> f.status() != FindingStatus.INSUFFICIENT_INFORMATION).toList();
        Map<UUID, List<ReviewAlert>> alerts = open(projectId).stream().collect(Collectors.groupingBy(ReviewAlert::decisionId));
        Map<UUID, List<UUID>> decisionsOf = new HashMap<>();
        List<Row> rows = review.all.stream().map(d -> {
            List<UUID> components = LinkResolver.components(d, model).stream().filter(id -> model.component(id).isPresent()).toList();
            components.forEach(id -> decisionsOf.computeIfAbsent(id, x -> new ArrayList<>()).add(d.id()));
            ArchitectureVersion reference = review.reference(d);
            return new Row(d, reference == null ? null : reference.number(), components, List.copyOf(LinkResolver.connections(d, model)),
                    risks.stream().filter(f -> f.componentIds().stream().anyMatch(components::contains))
                            .map(f -> new RiskRef(f.ruleId(), findings.describe(f.ruleId()).name(), f.severity())).distinct().toList(),
                    alerts.getOrDefault(d.id(), List.of()), gaps(d, review, components, alerts.getOrDefault(d.id(), List.of())));
        }).toList();
        List<UUID> critical = review.current.dependencies().critical();
        List<ComponentRow> components = model.components().stream().filter(Traits::isRuntime).filter(c -> !Traits.isClient(c))
                .map(c -> component(c, critical.contains(c.id()), decisionsOf.getOrDefault(c.id(), List.of()))).toList();
        return new Matrix(rows, components, ConflictDetector.detect(review.all, model));
    }

    private static ComponentRow component(ComponentNode c, boolean critical, List<UUID> decisionIds) {
        return new ComponentRow(c.id(), c.name(), c.type(), c.text("technology").orElse(null), c.criticality().name(), critical, decisionIds);
    }

    private Set<Gap> gaps(DecisionRecord d, Review review, List<UUID> components, List<ReviewAlert> alerts) {
        Set<Gap> gaps = EnumSet.noneOf(Gap.class);
        if (components.isEmpty()) {
            gaps.add(Gap.NO_COMPONENTS);
        }
        if (d.governance().owners().isEmpty()) {
            gaps.add(Gap.NO_OWNER);
        }
        if (d.status() != DecisionStatus.ACCEPTED) {
            return gaps;
        }
        if (d.governance().triggers().isEmpty()) {
            gaps.add(Gap.NO_TRIGGERS);
        }
        LocalDate last = Stream.of(d.governance().lastReviewedOn(), d.governance().decidedOn(),
                LocalDate.ofInstant(d.createdAt(), ZoneOffset.UTC)).filter(java.util.Objects::nonNull).findFirst().orElseThrow();
        if (ChronoUnit.DAYS.between(last, today()) > OLD_REVIEW_DAYS) {
            gaps.add(Gap.OLD_REVIEW);
        }
        ArchitectureState reference = review.state(review.reference(d));
        if (reference != null) {
            Set<UUID> changed = changedIds(ModelComparator.compare(reference.model(), review.current.model()));
            if (LinkResolver.components(d, review.current.model()).stream().anyMatch(changed::contains)
                    || LinkResolver.connections(d, review.current.model()).stream().anyMatch(changed::contains)) {
                gaps.add(Gap.ARCHITECTURE_MOVED_ON);
            }
        }
        if (alerts.stream().anyMatch(a -> a.classification() == Classification.INCOMPATIBLE
                || a.triggerType() == ReviewTrigger.Type.ASSUMPTION_EXPIRED)) {
            gaps.add(Gap.ASSUMPTION_NOT_MET);
        }
        return gaps;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReviewAlert> alerts(UUID projectId, UUID decisionId, boolean onlyOpen) {
        projects.get(projectId);
        return repository.alerts(projectId).stream().filter(a -> decisionId == null || a.decisionId().equals(decisionId))
                .filter(a -> !onlyOpen || a.status().isOpen()).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DecisionEvidence> evidence(UUID projectId, UUID decisionId) {
        return repository.evidence(projectId, decisions.get(projectId, decisionId).id());
    }

    @Override
    @Transactional(readOnly = true)
    public List<GovernanceEvent> events(UUID projectId, UUID decisionId, int limit) {
        projects.get(projectId);
        return repository.events(projectId, decisionId, limit);
    }
}
