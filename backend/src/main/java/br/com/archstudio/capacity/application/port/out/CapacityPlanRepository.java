package br.com.archstudio.capacity.application.port.out;

import br.com.archstudio.capacity.application.port.in.PlanCapacity.CapacityPlan;

import java.util.List;
import java.util.UUID;

public interface CapacityPlanRepository {

    void insert(CapacityPlan plan);

    List<CapacityPlan> findByProject(UUID projectId, int limit);

    boolean delete(UUID projectId, UUID id);
}
