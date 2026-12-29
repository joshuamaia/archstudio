package br.com.archstudio.decision.infrastructure.adapter.out.persistence;

import br.com.archstudio.decision.application.port.in.ManageDecisions.Revision;
import br.com.archstudio.decision.application.port.out.DecisionRepository;
import br.com.archstudio.decision.domain.model.DecisionGovernance;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.decision.domain.model.ReviewState;
import br.com.archstudio.shared.domain.exception.DomainException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class DecisionPersistenceAdapter implements DecisionRepository {

    @Entity(name = "ArchitectureDecisionRecord")
    @Table(name = "architecture_decision_record")
    static class DecisionEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public int number;
        public String title;
        @Enumerated(EnumType.STRING)
        public DecisionStatus status;
        @JdbcTypeCode(SqlTypes.JSON)
        public DecisionRecord.Content content;
        @JdbcTypeCode(SqlTypes.JSON)
        public List<UUID> componentIds;
        @JdbcTypeCode(SqlTypes.JSON)
        public List<UUID> relatedIds;
        public UUID versionId;
        public boolean aiSuggested;
        public Instant createdAt;
        public Instant updatedAt;
        @Version
        @Column(name = "lock_version")
        public Long revision;
        @JdbcTypeCode(SqlTypes.JSON)
        public DecisionGovernance governance;
        @Enumerated(EnumType.STRING)
        public ReviewState reviewState;
    }

    @Entity(name = "ArchitectureDecisionRevision")
    @Table(name = "architecture_decision_revision")
    static class RevisionEntity {
        @Id
        public UUID id;
        public UUID decisionId;
        public int revision;
        public String title;
        @Enumerated(EnumType.STRING)
        public DecisionStatus status;
        @JdbcTypeCode(SqlTypes.JSON)
        public DecisionRecord.Content content;
        public Instant createdAt;
        @JdbcTypeCode(SqlTypes.JSON)
        public DecisionGovernance governance;
        public String changeReason;
    }

    @Mapper
    interface DecisionMapper {
        DecisionRecord toDomain(DecisionEntity entity);

        Revision toDomain(RevisionEntity entity);

        @Mapping(target = "revision", ignore = true)
        @Mapping(target = "reviewState", ignore = true)
        void update(DecisionRecord decision, @MappingTarget DecisionEntity entity);

        default DecisionGovernance same(DecisionGovernance value) {
            return value;
        }

        default DecisionRecord.Content same(DecisionRecord.Content value) {
            return value;
        }
    }

    private final EntityManager em;
    private final DecisionMapper mapper;

    DecisionPersistenceAdapter(EntityManager em, DecisionMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public int nextNumber(UUID projectId) {
        // The project row serialises concurrent creations; the unique constraint is the last resort.
        em.createNativeQuery("select 1 from architecture_project where id = :id for update").setParameter("id", projectId)
                .getSingleResult();
        return em.createQuery("select coalesce(max(number), 0) + 1 from ArchitectureDecisionRecord where projectId = :id",
                Integer.class).setParameter("id", projectId).getSingleResult();
    }

    @Override
    public DecisionRecord insert(DecisionRecord decision) {
        DecisionEntity entity = new DecisionEntity();
        mapper.update(decision, entity);
        entity.reviewState = decision.reviewState();
        em.persist(entity);
        em.flush();
        return withRevision(entity, "");
    }

    @Override
    public DecisionRecord update(DecisionRecord decision, String reason) {
        DecisionEntity entity = em.find(DecisionEntity.class, decision.id());
        if (entity.revision != decision.revision()) {
            throw DomainException.conflict("stale-revision", "The decision was changed by another operation");
        }
        mapper.update(decision, entity);
        em.flush();
        return withRevision(entity, reason);
    }

    @Override
    public void changeReviewState(UUID id, ReviewState state) {
        em.flush();
        em.createQuery("update ArchitectureDecisionRecord set reviewState = :state where id = :id")
                .setParameter("state", state).setParameter("id", id).executeUpdate();
        em.clear();
    }

    private DecisionRecord withRevision(DecisionEntity e, String reason) {
        RevisionEntity revision = new RevisionEntity();
        revision.id = UUID.randomUUID();
        revision.decisionId = e.id;
        revision.revision = e.revision.intValue() + 1;
        revision.title = e.title;
        revision.status = e.status;
        revision.content = e.content;
        revision.createdAt = e.updatedAt;
        revision.governance = e.governance;
        revision.changeReason = reason;
        em.persist(revision);
        em.flush();
        return mapper.toDomain(e);
    }

    @Override
    public Optional<DecisionRecord> find(UUID projectId, UUID id) {
        return Optional.ofNullable(em.find(DecisionEntity.class, id)).filter(e -> e.projectId.equals(projectId))
                .map(mapper::toDomain);
    }

    @Override
    public List<DecisionRecord> findByProject(UUID projectId) {
        return em.createQuery("from ArchitectureDecisionRecord where projectId = :id order by number desc", DecisionEntity.class)
                .setParameter("id", projectId).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<Revision> revisions(UUID id) {
        return em.createQuery("from ArchitectureDecisionRevision where decisionId = :id order by revision desc", RevisionEntity.class)
                .setParameter("id", id).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public void delete(UUID id) {
        em.createQuery("delete from ArchitectureDecisionRecord where id = :id").setParameter("id", id).executeUpdate();
    }
}
