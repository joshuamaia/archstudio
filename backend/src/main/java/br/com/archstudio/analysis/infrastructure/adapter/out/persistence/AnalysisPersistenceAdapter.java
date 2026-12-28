package br.com.archstudio.analysis.infrastructure.adapter.out.persistence;

import br.com.archstudio.analysis.application.port.out.AnalysisRepository;
import br.com.archstudio.analysis.domain.model.AnalysisExecution;
import br.com.archstudio.analysis.domain.model.RuleConfiguration;
import br.com.archstudio.analysis.infrastructure.adapter.out.persistence.AnalysisEntities.AnalysisMapper;
import br.com.archstudio.analysis.infrastructure.adapter.out.persistence.AnalysisEntities.ExecutionEntity;
import br.com.archstudio.analysis.infrastructure.adapter.out.persistence.AnalysisEntities.RuleConfigurationEntity;
import br.com.archstudio.shared.domain.exception.DomainException;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
class AnalysisPersistenceAdapter implements AnalysisRepository {

    private final EntityManager em;
    private final AnalysisMapper mapper;

    AnalysisPersistenceAdapter(EntityManager em, AnalysisMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public void insert(AnalysisExecution execution) {
        em.persist(mapper.toEntity(execution));
        em.flush();
    }

    @Override
    public List<AnalysisExecution> findByProject(UUID projectId, int limit) {
        return em.createQuery("from AnalysisExecution where projectId = :id order by createdAt desc, id", ExecutionEntity.class)
                .setParameter("id", projectId).setMaxResults(limit).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public Optional<AnalysisExecution> find(UUID projectId, UUID executionId) {
        return Optional.ofNullable(em.find(ExecutionEntity.class, executionId))
                .filter(e -> e.projectId.equals(projectId)).map(mapper::toDomain);
    }

    @Override
    public void prune(UUID projectId, int keep) {
        em.createNativeQuery("""
                delete from analysis_execution where id in (
                    select id from analysis_execution where project_id = :id order by created_at desc offset :keep)""")
                .setParameter("id", projectId).setParameter("keep", keep).executeUpdate();
    }

    @Override
    public Map<String, RuleConfiguration> configurations() {
        return em.createQuery("from AnalysisRuleConfiguration", RuleConfigurationEntity.class).getResultList().stream()
                .collect(Collectors.toMap(e -> e.ruleId, mapper::toDomain));
    }

    @Override
    public RuleConfiguration save(RuleConfiguration configuration, Instant now) {
        RuleConfigurationEntity entity = em.find(RuleConfigurationEntity.class, configuration.ruleId());
        if (entity != null && entity.revision != configuration.revision()) {
            throw DomainException.conflict("stale-revision", "The rule was changed by another operation");
        }
        boolean isNew = entity == null;
        if (isNew) {
            entity = new RuleConfigurationEntity();
        }
        mapper.update(configuration, entity);
        entity.updatedAt = now;
        if (isNew) {
            em.persist(entity);
        }
        em.flush();
        return mapper.toDomain(entity);
    }
}
