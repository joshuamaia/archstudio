package br.com.archstudio.scoring.infrastructure.adapter.out.persistence;

import br.com.archstudio.scoring.application.port.in.ScoreArchitecture.StoredScore;
import br.com.archstudio.scoring.application.port.out.ScoreRepository;
import br.com.archstudio.scoring.domain.model.ArchitectureScore;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
class ScorePersistenceAdapter implements ScoreRepository {

    @Entity(name = "ArchitectureScore")
    @Table(name = "architecture_score")
    static class ScoreEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public UUID executionId;
        public BigDecimal overall;
        public BigDecimal coverage;
        @JdbcTypeCode(SqlTypes.JSON)
        public List<ArchitectureScore.DimensionScore> dimensions;
        public Instant createdAt;
        @Formula("(select e.version_number from analysis_execution e where e.id = execution_id)")
        public Integer versionNumber;
    }

    private final EntityManager em;

    ScorePersistenceAdapter(EntityManager em) {
        this.em = em;
    }

    @Override
    public void insert(UUID projectId, StoredScore s) {
        ScoreEntity entity = new ScoreEntity();
        entity.id = s.id();
        entity.projectId = projectId;
        entity.executionId = s.executionId();
        entity.overall = BigDecimal.valueOf(s.score().overall());
        entity.coverage = BigDecimal.valueOf(s.score().coverage());
        entity.dimensions = s.score().dimensions();
        entity.createdAt = s.createdAt();
        em.persist(entity);
        em.flush();
    }

    @Override
    public List<StoredScore> findByProject(UUID projectId, int limit) {
        return em.createQuery("from ArchitectureScore where projectId = :id order by createdAt desc, id", ScoreEntity.class)
                .setParameter("id", projectId).setMaxResults(limit).getResultList().stream()
                .map(e -> new StoredScore(e.id, e.executionId, e.versionNumber, e.createdAt,
                        new ArchitectureScore(e.overall.doubleValue(), e.coverage.doubleValue(), e.dimensions))).toList();
    }
}
