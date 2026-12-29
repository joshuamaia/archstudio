package br.com.archstudio.versioning.application.usecase;

import br.com.archstudio.analysis.application.port.in.AnalyseArchitecture;
import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.capacity.application.port.in.PlanCapacity;
import br.com.archstudio.capacity.domain.model.CapacityParameters;
import br.com.archstudio.cost.application.port.in.EstimateCosts;
import br.com.archstudio.cost.domain.model.CostParameters;
import br.com.archstudio.designer.application.port.in.DesignArchitecture;
import br.com.archstudio.designer.domain.service.ModelCopier;
import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.project.domain.model.Project;
import br.com.archstudio.scoring.application.port.in.ScoreArchitecture;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.versioning.application.port.in.ManageVersions;
import br.com.archstudio.versioning.application.port.out.VersionRepository;
import br.com.archstudio.versioning.domain.model.ArchitectureVersion;
import br.com.archstudio.versioning.domain.service.ModelComparator;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional
class VersioningService implements ManageVersions {

    /** Fixed reference workload: only the ratio between versions is meaningful. */
    private static final CapacityParameters REFERENCE_LOAD = new CapacityParameters(100d, 0, 0, 100, null, null, 0, 0, 0,
            0, 0, 100, 0, 0.7, 0, 1, Map.of());
    /** ISO 4217 code for "no currency": prices on components do not declare one. */
    private static final CostParameters REFERENCE_COST = new CostParameters("XXX", null, null, 1, Map.of());

    private final VersionRepository versions;
    private final SnapshotService snapshots;
    private final DesignArchitecture designer;
    private final ManageProjects projects;
    private final AnalyseArchitecture analysis;
    private final ScoreArchitecture scoring;
    private final PlanCapacity capacity;
    private final EstimateCosts costs;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    VersioningService(VersionRepository versions, SnapshotService snapshots, DesignArchitecture designer,
                      ManageProjects projects, AnalyseArchitecture analysis, ScoreArchitecture scoring,
                      PlanCapacity capacity, EstimateCosts costs, ApplicationEventPublisher events, Clock clock) {
        this.versions = versions;
        this.snapshots = snapshots;
        this.designer = designer;
        this.projects = projects;
        this.analysis = analysis;
        this.scoring = scoring;
        this.capacity = capacity;
        this.costs = costs;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public ArchitectureVersion publish(UUID projectId, String name, String description) {
        return publish(projectId, name, description, null);
    }

    private ArchitectureVersion publish(UUID projectId, String name, String description, Integer restoredFrom) {
        int number = projects.advanceVersion(projectId);
        var snapshot = snapshots.capture(projectId, null);
        if (snapshot.model().hasNoComponents()) {
            throw DomainException.invalid("empty-architecture", "Add components before publishing a version");
        }
        ArchitectureVersion version = new ArchitectureVersion(UUID.randomUUID(), projectId, number, name.strip(),
                description == null ? "" : description, snapshot.id(), restoredFrom,
                snapshot.model().components().size(), clock.instant());
        versions.insert(version);
        events.publishEvent(new VersionPublished(version));
        return version;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ArchitectureVersion> history(UUID projectId) {
        projects.get(projectId);
        return versions.findByProject(projectId);
    }

    @Override
    @Transactional(readOnly = true)
    public ArchitectureVersion get(UUID projectId, UUID versionId) {
        return versions.find(projectId, versionId).orElseThrow(() -> DomainException.notFound("Version", versionId));
    }

    @Override
    @Transactional(readOnly = true)
    public ArchitectureModel model(UUID projectId, UUID versionId) {
        return snapshots.read(projectId, versionId);
    }

    @Override
    public ArchitectureVersion restore(UUID projectId, UUID versionId, String description) {
        ArchitectureVersion origin = get(projectId, versionId);
        designer.overwrite(projectId, model(projectId, versionId));
        return publish(projectId, origin.name(), description, origin.number());
    }

    @Override
    public UUID duplicate(UUID projectId, UUID versionId, String projectName) {
        ArchitectureModel model = model(projectId, versionId);
        Project source = projects.get(projectId);
        Project copy = projects.create(new ManageProjects.CreateProject(projectName, source.description(),
                source.category(), source.tags(), source.requirements(), null));
        designer.overwrite(copy.id(), ModelCopier.withNewIds(model));
        return copy.id();
    }

    @Override
    @Transactional(readOnly = true)
    public Comparison compare(UUID projectId, UUID from, UUID to) {
        ArchitectureModel before = snapshots.read(projectId, from);
        ArchitectureModel after = snapshots.read(projectId, to);
        AnalysisReport oldReport = analysis.evaluate(before);
        AnalysisReport newReport = analysis.evaluate(after);
        Set<String> oldRules = violated(oldReport);
        Set<String> newRules = violated(newReport);
        return new Comparison(side(projectId, from, before, oldReport), side(projectId, to, after, newReport),
                ModelComparator.compare(before, after),
                oldRules.stream().filter(r -> !newRules.contains(r)).toList(),
                newRules.stream().filter(r -> !oldRules.contains(r)).toList());
    }

    private Side side(UUID projectId, UUID versionId, ArchitectureModel model, AnalysisReport report) {
        Map<Severity, Long> risks = new TreeMap<>(report.findings().stream()
                .filter(f -> f.status() != FindingStatus.INSUFFICIENT_INFORMATION)
                .collect(Collectors.groupingBy(Finding::severity, Collectors.counting())));
        return new Side(versionId == null ? null : get(projectId, versionId), model, scoring.score(report), risks,
                costs.calculate(model, REFERENCE_COST).monthly(),
                capacity.calculate(model, REFERENCE_LOAD).maxSustainableRps());
    }

    private static Set<String> violated(AnalysisReport report) {
        return report.findings().stream().filter(f -> f.status() != FindingStatus.INSUFFICIENT_INFORMATION)
                .map(Finding::ruleId).collect(Collectors.toCollection(TreeSet::new));
    }
}
