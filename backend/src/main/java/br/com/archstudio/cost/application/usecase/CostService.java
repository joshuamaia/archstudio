package br.com.archstudio.cost.application.usecase;

import br.com.archstudio.cost.application.port.in.EstimateCosts;
import br.com.archstudio.cost.application.port.out.CostEstimateRepository;
import br.com.archstudio.cost.domain.model.CostParameters;
import br.com.archstudio.cost.domain.model.CostResult;
import br.com.archstudio.cost.domain.service.CostCalculator;
import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
class CostService implements EstimateCosts {

    private static final int MAX_ESTIMATES = 50;

    private final ArchitectureSource source;
    private final CostEstimateRepository estimates;
    private final Clock clock;

    CostService(ArchitectureSource source, CostEstimateRepository estimates, Clock clock) {
        this.source = source;
        this.estimates = estimates;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public CostResult preview(UUID projectId, UUID versionId, CostParameters parameters) {
        return calculate(source.read(projectId, versionId), parameters);
    }

    @Override
    @Transactional(readOnly = true)
    public CostResult calculate(ArchitectureModel model, CostParameters parameters) {
        return CostCalculator.calculate(model, parameters);
    }

    @Override
    public CostEstimate save(UUID projectId, UUID versionId, String name, CostParameters parameters) {
        var snapshot = source.capture(projectId, versionId);
        if (estimates.findByProject(projectId, MAX_ESTIMATES).size() >= MAX_ESTIMATES) {
            throw DomainException.limit("too-many-estimates", "Delete an old estimate before saving another one");
        }
        CostEstimate estimate = new CostEstimate(UUID.randomUUID(), projectId, snapshot.id(), snapshot.versionNumber(),
                name.strip(), parameters, calculate(snapshot.model(), parameters), clock.instant());
        estimates.insert(estimate);
        return estimate;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CostEstimate> list(UUID projectId) {
        return estimates.findByProject(projectId, MAX_ESTIMATES);
    }

    @Override
    @Transactional(readOnly = true)
    public CostComparison compare(UUID leftId, UUID rightId) {
        CostEstimate left = find(leftId);
        CostEstimate right = find(rightId);
        if (!left.result().currency().equals(right.result().currency())) {
            throw DomainException.invalid("currency-mismatch",
                    "Estimates in different currencies cannot be compared without a verified exchange rate");
        }
        BigDecimal difference = right.result().monthly().subtract(left.result().monthly());
        BigDecimal percentage = left.result().monthly().signum() == 0 ? null
                : difference.multiply(BigDecimal.valueOf(100)).divide(left.result().monthly(), 2, RoundingMode.HALF_EVEN);
        return new CostComparison(left, right, difference, percentage);
    }

    @Override
    public void delete(UUID projectId, UUID id) {
        if (!estimates.delete(projectId, id)) {
            throw DomainException.notFound("Cost estimate", id);
        }
    }

    private CostEstimate find(UUID id) {
        return estimates.find(id).orElseThrow(() -> DomainException.notFound("Cost estimate", id));
    }
}
