package br.com.archstudio.resilience.infrastructure.adapter.out.persistence;

import br.com.archstudio.resilience.application.port.in.StudyResilience.ImpactComparison;
import br.com.archstudio.resilience.application.port.in.StudyResilience.Side;
import br.com.archstudio.resilience.application.port.out.ImpactComparisonRepository;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.mapstruct.Mapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@Transactional
class ImpactComparisonPersistenceAdapter implements ImpactComparisonRepository {

    @Entity(name = "ImpactComparison")
    @Table(name = "impact_comparison")
    static class ComparisonEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public String name;
        @JdbcTypeCode(SqlTypes.JSON)
        public SimulationConfig config;
        @Column(name = "left_side")
        @JdbcTypeCode(SqlTypes.JSON)
        public Side left;
        @Column(name = "right_side")
        @JdbcTypeCode(SqlTypes.JSON)
        public Side right;
        public Instant createdAt;
    }

    @Mapper
    interface ComparisonMapper {
        ImpactComparison toDomain(ComparisonEntity entity);

        ComparisonEntity toEntity(ImpactComparison comparison);

        default SimulationConfig same(SimulationConfig value) {
            return value;
        }

        default Side same(Side value) {
            return value;
        }
    }

    private final EntityManager em;
    private final ComparisonMapper mapper;

    ImpactComparisonPersistenceAdapter(EntityManager em, ComparisonMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public void insert(ImpactComparison comparison) {
        em.persist(mapper.toEntity(comparison));
        em.flush();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ImpactComparison> findByProject(UUID projectId) {
        return em.createQuery("from ImpactComparison where projectId = :id order by createdAt desc", ComparisonEntity.class)
                .setParameter("id", projectId).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ImpactComparison> find(UUID projectId, UUID id) {
        return Optional.ofNullable(em.find(ComparisonEntity.class, id)).filter(e -> e.projectId.equals(projectId))
                .map(mapper::toDomain);
    }

    @Override
    public boolean delete(UUID projectId, UUID id) {
        return em.createQuery("delete from ImpactComparison where id = :id and projectId = :project")
                .setParameter("id", id).setParameter("project", projectId).executeUpdate() > 0;
    }

    @Override
    public void prune(UUID projectId, int keep) {
        em.createNativeQuery("""
                delete from impact_comparison where id in (
                    select id from impact_comparison where project_id = :id order by created_at desc offset :keep)""")
                .setParameter("id", projectId).setParameter("keep", keep).executeUpdate();
    }
}
