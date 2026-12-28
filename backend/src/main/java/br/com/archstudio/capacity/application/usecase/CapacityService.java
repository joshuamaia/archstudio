package br.com.archstudio.capacity.application.usecase;

import br.com.archstudio.capacity.application.port.in.PlanCapacity;
import br.com.archstudio.capacity.application.port.out.CapacityPlanRepository;
import br.com.archstudio.capacity.domain.model.CapacityParameters;
import br.com.archstudio.capacity.domain.model.CapacityResult;
import br.com.archstudio.capacity.domain.service.CapacityCalculator;
import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
class CapacityService implements PlanCapacity {

    private static final int MAX_PLANS = 50;

    private final ArchitectureSource source;
    private final CapacityPlanRepository plans;
    private final Clock clock;

    CapacityService(ArchitectureSource source, CapacityPlanRepository plans, Clock clock) {
        this.source = source;
        this.plans = plans;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public CapacityResult preview(UUID projectId, UUID versionId, CapacityParameters parameters) {
        return calculate(source.read(projectId, versionId), parameters);
    }

    @Override
    @Transactional(readOnly = true)
    public CapacityResult calculate(ArchitectureModel model, CapacityParameters parameters) {
        return CapacityCalculator.calculate(model, parameters);
    }

    @Override
    public CapacityPlan save(UUID projectId, UUID versionId, String name, CapacityParameters parameters) {
        var snapshot = source.capture(projectId, versionId);
        if (plans.findByProject(projectId, MAX_PLANS).size() >= MAX_PLANS) {
            throw DomainException.limit("too-many-plans", "Delete an old capacity plan before saving another one");
        }
        CapacityPlan plan = new CapacityPlan(UUID.randomUUID(), projectId, snapshot.id(), snapshot.versionNumber(),
                name.strip(), parameters, calculate(snapshot.model(), parameters), clock.instant());
        plans.insert(plan);
        return plan;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CapacityPlan> list(UUID projectId) {
        return plans.findByProject(projectId, MAX_PLANS);
    }

    @Override
    public void delete(UUID projectId, UUID id) {
        if (!plans.delete(projectId, id)) {
            throw DomainException.notFound("Capacity plan", id);
        }
    }
}
