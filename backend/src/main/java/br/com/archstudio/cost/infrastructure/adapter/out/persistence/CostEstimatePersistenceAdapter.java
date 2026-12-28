package br.com.archstudio.cost.infrastructure.adapter.out.persistence;

import br.com.archstudio.cost.application.port.in.EstimateCosts.CostEstimate;
import br.com.archstudio.cost.application.port.out.CostEstimateRepository;
import br.com.archstudio.cost.domain.model.CostParameters;
import br.com.archstudio.cost.domain.model.CostResult;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class CostEstimatePersistenceAdapter implements CostEstimateRepository {

    @Entity(name = "CostEstimate")
    @Table(name = "cost_estimate")
    static class CostEstimateEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public UUID snapshotId;
        public Integer versionNumber;
        public String name;
        @Column(length = 3, columnDefinition = "char(3)")
        @JdbcTypeCode(SqlTypes.CHAR)
        public String currency;
        public BigDecimal monthlyTotal;
        @JdbcTypeCode(SqlTypes.JSON)
        public CostParameters parameters;
        @JdbcTypeCode(SqlTypes.JSON)
        public CostResult result;
        public Instant createdAt;
    }

    @Mapper
    interface CostEstimateMapper {
        CostEstimate toDomain(CostEstimateEntity entity);

        @Mapping(target = "currency", source = "result.currency")
        @Mapping(target = "monthlyTotal", source = "result.monthly")
        CostEstimateEntity toEntity(CostEstimate estimate);

        default CostParameters same(CostParameters value) {
            return value;
        }

        default CostResult same(CostResult value) {
            return value;
        }
    }

    private final EntityManager em;
    private final CostEstimateMapper mapper;

    CostEstimatePersistenceAdapter(EntityManager em, CostEstimateMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public void insert(CostEstimate estimate) {
        em.persist(mapper.toEntity(estimate));
        em.flush();
    }

    @Override
    public Optional<CostEstimate> find(UUID id) {
        return Optional.ofNullable(em.find(CostEstimateEntity.class, id)).map(mapper::toDomain);
    }

    @Override
    public List<CostEstimate> findByProject(UUID projectId, int limit) {
        return em.createQuery("from CostEstimate where projectId = :id order by createdAt desc", CostEstimateEntity.class)
                .setParameter("id", projectId).setMaxResults(limit).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public boolean delete(UUID projectId, UUID id) {
        return em.createQuery("delete from CostEstimate where id = :id and projectId = :project")
                .setParameter("id", id).setParameter("project", projectId).executeUpdate() > 0;
    }
}
