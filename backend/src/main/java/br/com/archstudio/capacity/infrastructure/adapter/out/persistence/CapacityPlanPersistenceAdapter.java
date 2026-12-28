package br.com.archstudio.capacity.infrastructure.adapter.out.persistence;

import br.com.archstudio.capacity.application.port.in.PlanCapacity.CapacityPlan;
import br.com.archstudio.capacity.application.port.out.CapacityPlanRepository;
import br.com.archstudio.capacity.domain.model.CapacityParameters;
import br.com.archstudio.capacity.domain.model.CapacityResult;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.mapstruct.Mapper;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
class CapacityPlanPersistenceAdapter implements CapacityPlanRepository {

    @Entity(name = "CapacityPlan")
    @Table(name = "capacity_plan")
    static class CapacityPlanEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public UUID snapshotId;
        public Integer versionNumber;
        public String name;
        @JdbcTypeCode(SqlTypes.JSON)
        public CapacityParameters parameters;
        @JdbcTypeCode(SqlTypes.JSON)
        public CapacityResult result;
        public Instant createdAt;
    }

    @Mapper
    interface CapacityPlanMapper {
        CapacityPlan toDomain(CapacityPlanEntity entity);

        CapacityPlanEntity toEntity(CapacityPlan plan);

        default CapacityParameters same(CapacityParameters value) {
            return value;
        }

        default CapacityResult same(CapacityResult value) {
            return value;
        }
    }

    private final EntityManager em;
    private final CapacityPlanMapper mapper;

    CapacityPlanPersistenceAdapter(EntityManager em, CapacityPlanMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public void insert(CapacityPlan plan) {
        em.persist(mapper.toEntity(plan));
        em.flush();
    }

    @Override
    public List<CapacityPlan> findByProject(UUID projectId, int limit) {
        return em.createQuery("from CapacityPlan where projectId = :id order by createdAt desc", CapacityPlanEntity.class)
                .setParameter("id", projectId).setMaxResults(limit).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public boolean delete(UUID projectId, UUID id) {
        return em.createQuery("delete from CapacityPlan where id = :id and projectId = :project")
                .setParameter("id", id).setParameter("project", projectId).executeUpdate() > 0;
    }
}
