package br.com.archstudio.designer.infrastructure.adapter.out.persistence;

import br.com.archstudio.designer.application.port.out.WorkspaceRepository;
import br.com.archstudio.designer.domain.model.Workspace;
import br.com.archstudio.designer.infrastructure.adapter.out.persistence.DesignerEntities.ComponentEntity;
import br.com.archstudio.designer.infrastructure.adapter.out.persistence.DesignerEntities.ConnectionEntity;
import br.com.archstudio.designer.infrastructure.adapter.out.persistence.DesignerEntities.DesignerMapper;
import br.com.archstudio.designer.infrastructure.adapter.out.persistence.DesignerEntities.WorkspaceEntity;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Repository
class WorkspacePersistenceAdapter implements WorkspaceRepository {

    private final EntityManager em;
    private final DesignerMapper mapper;

    WorkspacePersistenceAdapter(EntityManager em, DesignerMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public void create(UUID projectId, Instant now) {
        WorkspaceEntity entity = new WorkspaceEntity();
        entity.projectId = projectId;
        entity.groups = List.of();
        entity.updatedAt = now;
        em.persist(entity);
        em.flush();
    }

    @Override
    public Optional<Workspace> find(UUID projectId) {
        return Optional.ofNullable(em.find(WorkspaceEntity.class, projectId)).map(w -> {
            List<ComponentNode> components = components(projectId).stream().map(mapper::toDomain).toList();
            Set<UUID> known = components.stream().map(ComponentNode::id).collect(Collectors.toSet());
            // Another transaction may save between the two queries: a connection never points at something that was not read.
            List<ConnectionEdge> connections = connections(projectId).stream().map(mapper::toDomain)
                    .filter(e -> known.contains(e.sourceId()) && known.contains(e.targetId())).toList();
            return new Workspace(projectId, w.revision, w.updatedAt, new ArchitectureModel(components, connections, w.groups));
        });
    }

    /** Writes only the difference: untouched rows are neither deleted nor updated. */
    @Override
    public Workspace replace(UUID projectId, ArchitectureModel model, Long expectedRevision, Instant now) {
        WorkspaceEntity workspace = em.find(WorkspaceEntity.class, projectId, LockModeType.PESSIMISTIC_WRITE);
        if (workspace == null) {
            throw DomainException.notFound("Project", projectId);
        }
        if (expectedRevision != null && !expectedRevision.equals(workspace.revision)) {
            throw DomainException.conflict("stale-revision",
                    "The architecture was changed by another operation. Reload it before saving.");
        }
        List<ComponentEntity> storedComponents = components(projectId);
        List<ConnectionEntity> storedConnections = connections(projectId);
        Set<UUID> componentIds = model.components().stream().map(ComponentNode::id).collect(Collectors.toSet());
        Set<UUID> connectionIds = model.connections().stream().map(ConnectionEdge::id).collect(Collectors.toSet());
        storedConnections.stream().filter(e -> !connectionIds.contains(e.id)).forEach(em::remove);
        storedComponents.stream().filter(e -> !componentIds.contains(e.id)).forEach(em::remove);

        Map<UUID, ComponentEntity> componentsById = storedComponents.stream()
                .collect(Collectors.toMap(e -> e.id, Function.identity()));
        int position = 0;
        for (ComponentNode c : model.components()) {
            ComponentEntity entity = componentsById.get(c.id());
            boolean isNew = entity == null;
            if (isNew) {
                entity = new ComponentEntity();
                entity.projectId = projectId;
            }
            if (isNew || !mapper.toDomain(entity).equals(c)) {
                mapper.update(c, entity);
            }
            entity.position = position++;
            if (isNew) {
                em.persist(entity);
            }
        }
        Map<UUID, ConnectionEntity> connectionsById = storedConnections.stream()
                .collect(Collectors.toMap(e -> e.id, Function.identity()));
        position = 0;
        for (ConnectionEdge c : model.connections()) {
            ConnectionEntity entity = connectionsById.get(c.id());
            boolean isNew = entity == null;
            if (isNew) {
                entity = new ConnectionEntity();
                entity.projectId = projectId;
            }
            if (isNew || !mapper.toDomain(entity).equals(c)) {
                mapper.update(c, entity);
            }
            entity.position = position++;
            if (isNew) {
                em.persist(entity);
            }
        }
        workspace.groups = model.groups();
        workspace.updatedAt = now;
        em.flush();
        return new Workspace(projectId, workspace.revision, now, model);
    }

    private List<ComponentEntity> components(UUID projectId) {
        return em.createQuery("from ArchitectureComponent where projectId = :id order by position", ComponentEntity.class)
                .setParameter("id", projectId).getResultList();
    }

    private List<ConnectionEntity> connections(UUID projectId) {
        return em.createQuery("from ArchitectureConnection where projectId = :id order by position", ConnectionEntity.class)
                .setParameter("id", projectId).getResultList();
    }
}
