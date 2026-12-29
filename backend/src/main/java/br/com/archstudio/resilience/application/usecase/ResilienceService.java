package br.com.archstudio.resilience.application.usecase;

import br.com.archstudio.designer.application.port.in.DesignArchitecture;
import br.com.archstudio.resilience.application.port.in.StudyResilience;
import br.com.archstudio.resilience.application.port.out.ImpactComparisonRepository;
import br.com.archstudio.resilience.domain.model.BlastRadius;
import br.com.archstudio.resilience.domain.model.ResilienceIndicators;
import br.com.archstudio.resilience.domain.model.ResiliencePolicy;
import br.com.archstudio.resilience.domain.service.BlastRadiusCalculator;
import br.com.archstudio.resilience.domain.service.DependencyAnalyzer;
import br.com.archstudio.resilience.domain.service.PolicyApplier;
import br.com.archstudio.resilience.domain.service.ResilienceScorer;
import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.infrastructure.configuration.ArchStudioProperties;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationResult;
import br.com.archstudio.simulation.domain.service.SimulationEngine;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

/** Not transactional as a whole: simulations must not hold a database connection. */
@Service
class ResilienceService implements StudyResilience {

    private static final int MAX_POLICIES = 500;
    private static final SimulationEngine.Observer SILENT = new SimulationEngine.Observer() {
        @Override
        public void frame(SimulationResult.Frame frame, List<SimulationResult.Event> events) {
            // Only the final result matters here.
        }

        @Override
        public boolean cancelled() {
            return Thread.currentThread().isInterrupted();
        }
    };

    private final ArchitectureSource source;
    private final DesignArchitecture designer;
    private final SimulateArchitecture simulations;
    private final ImpactComparisonRepository comparisons;
    private final ReportWriter reports;
    private final Clock clock;
    private final int historyLimit;

    ResilienceService(ArchitectureSource source, DesignArchitecture designer, SimulateArchitecture simulations,
                      ImpactComparisonRepository comparisons, ReportWriter reports, Clock clock, ArchStudioProperties properties) {
        this.source = source;
        this.designer = designer;
        this.simulations = simulations;
        this.comparisons = comparisons;
        this.reports = reports;
        this.clock = clock;
        this.historyLimit = properties.limits().maxHistoryPerProject();
    }

    @Override
    public Overview overview(UUID projectId, UUID versionId) {
        ArchitectureModel model = source.read(projectId, versionId);
        var dependencies = DependencyAnalyzer.analyse(model);
        return new Overview(dependencies, ResilienceScorer.score(model, dependencies), PolicyApplier.policies(model),
                PolicyApplier.applicable(model));
    }

    @Override
    public ResilienceIndicators indicators(ArchitectureModel model) {
        return ResilienceScorer.score(model, DependencyAnalyzer.analyse(model));
    }

    @Override
    public long configure(UUID projectId, List<ResiliencePolicy> policies, long revision) {
        limit(policies);
        ArchitectureModel model = designer.load(projectId).model();
        return designer.save(projectId, PolicyApplier.apply(model, policies), revision).revision();
    }

    @Override
    public BlastRadius impact(UUID projectId, UUID executionId) {
        var execution = simulations.get(projectId, executionId);
        if (execution.summary() == null) {
            throw DomainException.conflict("simulation-without-result", "The simulation did not finish");
        }
        return BlastRadiusCalculator.calculate(source.snapshot(projectId, execution.snapshotId()), execution.config(),
                execution.summary(), simulations.events(projectId, executionId));
    }

    @Override
    public ImpactComparison compare(UUID projectId, CompareScenario c) {
        ImpactComparison comparison = new ImpactComparison(UUID.randomUUID(), projectId, c.name().strip(), c.config(),
                side(projectId, c.left(), c.config()), side(projectId, c.right(), c.config()), clock.instant());
        comparisons.insert(comparison);
        comparisons.prune(projectId, historyLimit);
        return comparison;
    }

    private Side side(UUID projectId, Variant variant, SimulationConfig config) {
        limit(variant.policies());
        var snapshot = source.capture(projectId, variant.versionId());
        ArchitectureModel base = variant.withoutMechanisms() ? PolicyApplier.withoutMechanisms(snapshot.model()) : snapshot.model();
        ArchitectureModel model = PolicyApplier.apply(base, variant.policies());
        SimulationResult result = SimulationEngine.run(model, config, SILENT);
        return new Side(variant, snapshot.versionNumber(), result.summary(),
                BlastRadiusCalculator.calculate(model, config, result.summary(), result.events()), indicators(model));
    }

    private static void limit(List<ResiliencePolicy> policies) {
        if (policies.size() > MAX_POLICIES) {
            throw DomainException.limit("too-many-policies", "Apply at most %d mechanisms at a time".formatted(MAX_POLICIES));
        }
    }

    @Override
    public List<ImpactComparison> comparisons(UUID projectId) {
        return comparisons.findByProject(projectId);
    }

    @Override
    public ImpactComparison comparison(UUID projectId, UUID id) {
        return comparisons.find(projectId, id).orElseThrow(() -> DomainException.notFound("Comparison", id));
    }

    @Override
    public void deleteComparison(UUID projectId, UUID id) {
        if (!comparisons.delete(projectId, id)) {
            throw DomainException.notFound("Comparison", id);
        }
    }

    @Override
    public String impactReport(UUID projectId, UUID executionId) {
        var execution = simulations.get(projectId, executionId);
        BlastRadius impact = impact(projectId, executionId);
        return reports.impact(execution.name(), execution.summary(), impact, source.snapshot(projectId, execution.snapshotId()));
    }

    @Override
    public String comparisonReport(UUID projectId, UUID id) {
        return reports.comparison(comparison(projectId, id));
    }
}
