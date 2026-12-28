package br.com.archstudio.simulation.infrastructure.adapter.out.persistence;

import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.Scenario;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.SimulationExecution;
import br.com.archstudio.simulation.application.port.out.SimulationRepository;
import br.com.archstudio.simulation.domain.model.SimulationResult.Event;
import br.com.archstudio.simulation.infrastructure.adapter.out.persistence.SimulationEntities.EventEntity;
import br.com.archstudio.simulation.infrastructure.adapter.out.persistence.SimulationEntities.ExecutionEntity;
import br.com.archstudio.simulation.infrastructure.adapter.out.persistence.SimulationEntities.ScenarioEntity;
import br.com.archstudio.simulation.infrastructure.adapter.out.persistence.SimulationEntities.SimulationMapper;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@Transactional
class SimulationPersistenceAdapter implements SimulationRepository {

    private final EntityManager em;
    private final SimulationMapper mapper;

    SimulationPersistenceAdapter(EntityManager em, SimulationMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public void insert(SimulationExecution execution) {
        em.persist(mapper.toEntity(execution));
        em.flush();
    }

    @Override
    public void finish(SimulationExecution e, List<Event> events) {
        ExecutionEntity entity = em.find(ExecutionEntity.class, e.id());
        if (entity == null) {
            return; // The project was deleted while the simulation was running.
        }
        entity.status = e.status();
        entity.summary = e.summary();
        entity.frames = e.frames();
        entity.durationMs = e.durationMs();
        events.forEach(event -> em.persist(mapper.toEntity(e.id(), event)));
        em.flush();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SimulationExecution> findByProject(UUID projectId, int limit) {
        // Frames are large, so the listing selects every column except them.
        return em.createQuery("""
                        select e.id, e.projectId, e.snapshotId, e.versionId, e.versionNumber, e.scenarioId, e.name, e.status,
                               e.config, e.summary, e.durationMs, e.createdAt
                        from SimulationExecution e where e.projectId = :id order by e.createdAt desc""", Object[].class)
                .setParameter("id", projectId).setMaxResults(limit).getResultList().stream().map(r -> {
                    ExecutionEntity e = new ExecutionEntity();
                    e.id = (UUID) r[0];
                    e.projectId = (UUID) r[1];
                    e.snapshotId = (UUID) r[2];
                    e.versionId = (UUID) r[3];
                    e.versionNumber = (Integer) r[4];
                    e.scenarioId = (UUID) r[5];
                    e.name = (String) r[6];
                    e.status = (br.com.archstudio.simulation.application.port.in.SimulateArchitecture.Status) r[7];
                    e.config = (br.com.archstudio.simulation.domain.model.SimulationConfig) r[8];
                    e.summary = (br.com.archstudio.simulation.domain.model.SimulationResult.Summary) r[9];
                    e.durationMs = (Long) r[10];
                    e.createdAt = (Instant) r[11];
                    return mapper.toDomain(e);
                }).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SimulationExecution> find(UUID projectId, UUID id) {
        return Optional.ofNullable(em.find(ExecutionEntity.class, id)).filter(e -> e.projectId.equals(projectId))
                .map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Event> events(UUID executionId) {
        return em.createQuery("from SimulationEvent where executionId = :id order by sequence", EventEntity.class)
                .setParameter("id", executionId).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public boolean delete(UUID projectId, UUID id) {
        return em.createQuery("delete from SimulationExecution where id = :id and projectId = :project and status <> 'RUNNING'")
                .setParameter("id", id).setParameter("project", projectId).executeUpdate() > 0;
    }

    @Override
    public void prune(UUID projectId, int keep) {
        em.createNativeQuery("""
                delete from simulation_execution where status <> 'RUNNING' and id in (
                    select id from simulation_execution where project_id = :id order by created_at desc offset :keep)""")
                .setParameter("id", projectId).setParameter("keep", keep).executeUpdate();
    }

    @Override
    public int failRunning() {
        return em.createQuery("update SimulationExecution set status = 'FAILED' where status = 'RUNNING'").executeUpdate();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Scenario> scenarios(UUID projectId) {
        return em.createQuery("from SimulationScenario where projectId = :id order by updatedAt desc", ScenarioEntity.class)
                .setParameter("id", projectId).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public Scenario save(Scenario s, Instant now) {
        ScenarioEntity entity;
        if (s.id() == null) {
            entity = new ScenarioEntity();
            entity.id = UUID.randomUUID();
            entity.projectId = s.projectId();
            entity.createdAt = now;
        } else {
            entity = em.find(ScenarioEntity.class, s.id());
            if (entity == null || !entity.projectId.equals(s.projectId())) {
                throw DomainException.notFound("Scenario", s.id());
            }
            if (entity.revision != s.revision()) {
                throw DomainException.conflict("stale-revision", "The scenario was changed by another operation");
            }
        }
        entity.name = s.name();
        entity.config = s.config();
        entity.updatedAt = now;
        if (s.id() == null) {
            em.persist(entity);
        }
        em.flush();
        return mapper.toDomain(entity);
    }

    @Override
    public boolean deleteScenario(UUID projectId, UUID id) {
        return em.createQuery("delete from SimulationScenario where id = :id and projectId = :project")
                .setParameter("id", id).setParameter("project", projectId).executeUpdate() > 0;
    }
}
