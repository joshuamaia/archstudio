package br.com.archstudio.governance.infrastructure.adapter.out.persistence;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.governance.application.port.out.GovernanceRepository;
import br.com.archstudio.governance.domain.model.DecisionEvidence;
import br.com.archstudio.governance.domain.model.Evidence;
import br.com.archstudio.governance.domain.model.GovernanceAssessment;
import br.com.archstudio.governance.domain.model.GovernanceEvent;
import br.com.archstudio.governance.domain.model.GovernanceMetrics;
import br.com.archstudio.governance.domain.model.ReviewAlert;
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
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@Transactional
class GovernancePersistenceAdapter implements GovernanceRepository {

    private static final int KEPT_ASSESSMENTS = 365;

    @Entity(name = "DecisionReviewAlert")
    @Table(name = "decision_review_alert")
    static class AlertEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public UUID decisionId;
        public UUID triggerId;
        @Enumerated(EnumType.STRING)
        public ReviewTrigger.Type triggerType;
        @Enumerated(EnumType.STRING)
        public ReviewAlert.Source source;
        @Enumerated(EnumType.STRING)
        public Severity severity;
        @Enumerated(EnumType.STRING)
        public ReviewAlert.Classification classification;
        @Enumerated(EnumType.STRING)
        public ReviewAlert.Status status;
        public String fingerprint;
        @JdbcTypeCode(SqlTypes.JSON)
        public Evidence evidence;
        public Instant firstSeenAt;
        public Instant lastSeenAt;
        public Instant closedAt;
        @Enumerated(EnumType.STRING)
        public ReviewAlert.Resolution resolution;
        public String note;
        @Version
        @Column(name = "lock_version")
        public Long revision;
    }

    @Entity(name = "DecisionEvidence")
    @Table(name = "decision_evidence")
    static class EvidenceEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public UUID decisionId;
        public UUID triggerId;
        public UUID simulationId;
        @Enumerated(EnumType.STRING)
        public DecisionEvidence.Outcome outcome;
        @JdbcTypeCode(SqlTypes.JSON)
        public Evidence evidence;
        public Instant createdAt;
    }

    @Entity(name = "GovernanceEvent")
    @Table(name = "governance_event")
    static class EventEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public UUID decisionId;
        public UUID alertId;
        @Enumerated(EnumType.STRING)
        public GovernanceEvent.Type type;
        public String note;
        public Instant createdAt;
    }

    @Entity(name = "GovernanceAssessment")
    @Table(name = "governance_assessment")
    static class AssessmentEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public int versionNumber;
        @Enumerated(EnumType.STRING)
        public ReviewAlert.Source source;
        public BigDecimal resilienceScore;
        public BigDecimal governanceScore;
        public BigDecimal driftScore;
        public int openAlerts;
        public int pendingReviews;
        @JdbcTypeCode(SqlTypes.JSON)
        public GovernanceMetrics metrics;
        public Instant createdAt;
    }

    @Mapper
    interface GovernanceMapper {
        /** The two ignored names are operations of the record, not properties. */
        @Mapping(target = "acknowledged", ignore = true)
        @Mapping(target = "cleared", ignore = true)
        ReviewAlert toDomain(AlertEntity entity);

        @Mapping(target = "revision", ignore = true)
        void update(ReviewAlert alert, @MappingTarget AlertEntity entity);

        DecisionEvidence toDomain(EvidenceEntity entity);

        EvidenceEntity toEntity(DecisionEvidence evidence);

        GovernanceEvent toDomain(EventEntity entity);

        EventEntity toEntity(GovernanceEvent event);

        GovernanceAssessment toDomain(AssessmentEntity entity);

        default Evidence same(Evidence value) {
            return value;
        }

        default GovernanceMetrics same(GovernanceMetrics value) {
            return value;
        }
    }

    private final EntityManager em;
    private final GovernanceMapper mapper;

    GovernancePersistenceAdapter(EntityManager em, GovernanceMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public void lock(UUID projectId) {
        em.createNativeQuery("select cast(pg_advisory_xact_lock(hashtextextended(:id, 5)) as text)")
                .setParameter("id", projectId.toString()).getSingleResult();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReviewAlert> alerts(UUID projectId) {
        return em.createQuery("from DecisionReviewAlert where projectId = :id order by lastSeenAt desc, id", AlertEntity.class)
                .setParameter("id", projectId).getResultList().stream().map(mapper::toDomain)
                .sorted(Comparator.comparing(ReviewAlert::severity).reversed()).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ReviewAlert> alert(UUID projectId, UUID id) {
        return Optional.ofNullable(em.find(AlertEntity.class, id)).filter(a -> a.projectId.equals(projectId)).map(mapper::toDomain);
    }

    @Override
    public ReviewAlert save(ReviewAlert alert) {
        AlertEntity entity = em.find(AlertEntity.class, alert.id());
        if (entity == null) {
            entity = new AlertEntity();
            mapper.update(alert, entity);
            em.persist(entity);
        } else {
            if (entity.revision != alert.revision()) {
                throw DomainException.conflict("stale-revision", "The alert was changed by another operation");
            }
            mapper.update(alert, entity);
        }
        em.flush();
        return mapper.toDomain(entity);
    }

    @Override
    public void add(DecisionEvidence evidence) {
        em.persist(mapper.toEntity(evidence));
        em.flush();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DecisionEvidence> evidence(UUID projectId, UUID decisionId) {
        return em.createQuery("from DecisionEvidence where projectId = :project and decisionId = :id order by createdAt desc", EvidenceEntity.class)
                .setParameter("project", projectId).setParameter("id", decisionId).setMaxResults(100).getResultList().stream()
                .map(mapper::toDomain).toList();
    }

    @Override
    public void add(GovernanceEvent event) {
        em.persist(mapper.toEntity(event));
        em.flush();
    }

    @Override
    @Transactional(readOnly = true)
    public List<GovernanceEvent> events(UUID projectId, UUID decisionId, int limit) {
        return em.createQuery("""
                        from GovernanceEvent where projectId = :project and (:decision is null or decisionId = :decision)
                        order by createdAt desc""", EventEntity.class)
                .setParameter("project", projectId).setParameter("decision", decisionId).setMaxResults(limit).getResultList()
                .stream().map(mapper::toDomain).toList();
    }

    @Override
    public void record(GovernanceAssessment a) {
        AssessmentEntity entity = em.createQuery("from GovernanceAssessment where projectId = :id order by createdAt desc", AssessmentEntity.class)
                .setParameter("id", a.projectId()).setMaxResults(1).getResultList().stream()
                .filter(e -> e.versionNumber == a.versionNumber() && day(e.createdAt).equals(day(a.createdAt()))).findFirst().orElse(null);
        boolean isNew = entity == null;
        if (isNew) {
            entity = new AssessmentEntity();
            entity.id = a.id();
            entity.projectId = a.projectId();
            entity.versionNumber = a.versionNumber();
        }
        entity.source = a.source();
        entity.metrics = a.metrics();
        entity.resilienceScore = BigDecimal.valueOf(a.metrics().resilience().resilience());
        entity.governanceScore = a.metrics().governanceScore() == null ? null : BigDecimal.valueOf(a.metrics().governanceScore());
        entity.driftScore = BigDecimal.valueOf(a.metrics().driftScore());
        entity.openAlerts = a.metrics().alertsBySeverity().values().stream().mapToInt(Long::intValue).sum();
        entity.pendingReviews = a.metrics().pendingReview();
        entity.createdAt = a.createdAt();
        if (isNew) {
            em.persist(entity);
        }
        em.flush();
        em.createNativeQuery("""
                delete from governance_assessment where id in (
                    select id from governance_assessment where project_id = :id order by created_at desc offset :keep)""")
                .setParameter("id", a.projectId()).setParameter("keep", KEPT_ASSESSMENTS).executeUpdate();
    }

    private static LocalDate day(Instant instant) {
        return LocalDate.ofInstant(instant, ZoneOffset.UTC);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GovernanceAssessment> assessments(UUID projectId, int limit) {
        return em.createQuery("from GovernanceAssessment where projectId = :id order by createdAt desc", AssessmentEntity.class)
                .setParameter("id", projectId).setMaxResults(limit).getResultList().reversed().stream().map(mapper::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<UUID> projectsWithDates(LocalDate today) {
        return em.createNativeQuery("""
                        select distinct d.project_id from architecture_decision_record d,
                               jsonb_array_elements(coalesce(d.governance -> 'triggers', '[]')) t
                        where d.status = 'ACCEPTED' and t ->> 'type' in ('ASSUMPTION_EXPIRED', 'REVIEW_DATE')
                          and t ->> 'value' <= :today""", UUID.class)
                .setParameter("today", today.toString()).getResultList();
    }
}
