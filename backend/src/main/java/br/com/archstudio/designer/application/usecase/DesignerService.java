package br.com.archstudio.designer.application.usecase;

import br.com.archstudio.catalog.application.port.in.BrowseCatalog;
import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.designer.application.port.in.DesignArchitecture;
import br.com.archstudio.designer.application.port.out.WorkspaceRepository;
import br.com.archstudio.designer.domain.model.Workspace;
import br.com.archstudio.designer.domain.service.ArchitectureValidator;
import br.com.archstudio.designer.domain.service.ModelCopier;
import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.project.application.port.out.ProjectWorkspace;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

@Service
@Transactional
class DesignerService implements DesignArchitecture, ProjectWorkspace {

    private final WorkspaceRepository workspaces;
    private final BrowseCatalog catalog;
    private final ArchitectureValidator validator;
    /** Lazy: the project module calls this service through {@link ProjectWorkspace}. */
    private final ObjectProvider<ManageProjects> projects;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    DesignerService(WorkspaceRepository workspaces, BrowseCatalog catalog, ArchitectureValidator validator,
                    ObjectProvider<ManageProjects> projects, ApplicationEventPublisher events, Clock clock) {
        this.workspaces = workspaces;
        this.catalog = catalog;
        this.validator = validator;
        this.projects = projects;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public void initialise(UUID projectId, String templateId) {
        workspaces.create(projectId, clock.instant());
        if (templateId != null && !templateId.isBlank()) {
            store(projectId, ModelCopier.withNewIds(catalog.template(templateId).model()), null);
        }
    }

    @Override
    public void copy(UUID sourceProjectId, UUID targetProjectId) {
        workspaces.create(targetProjectId, clock.instant());
        store(targetProjectId, ModelCopier.withNewIds(load(sourceProjectId).model()), null);
    }

    @Override
    @Transactional(readOnly = true)
    public Workspace load(UUID projectId) {
        return workspaces.find(projectId).orElseThrow(() -> DomainException.notFound("Project", projectId));
    }

    @Override
    public Workspace save(UUID projectId, ArchitectureModel model, long expectedRevision) {
        return change(projectId, model, expectedRevision);
    }

    @Override
    public Workspace overwrite(UUID projectId, ArchitectureModel model) {
        return change(projectId, model, null);
    }

    @Override
    @Transactional(readOnly = true)
    public ArchitectureModel validate(ArchitectureModel model) {
        Map<String, ComponentTemplate> types = catalog.componentsByType();
        ArchitectureModel normalised = new ArchitectureModel(model.components().stream().map(c -> {
            ComponentTemplate type = types.get(c.type());
            return type == null ? c : new ComponentNode(c.id(), c.type(), type.category(), c.name(), c.description(),
                    c.x(), c.y(), c.groupId(), c.properties());
        }).toList(), model.connections(), model.groups());
        validator.validate(normalised, types.keySet());
        return normalised;
    }

    @Override
    public ComponentNode putComponent(UUID projectId, ComponentNode component) {
        Workspace w = load(projectId);
        List<ComponentNode> next = put(w.model().components(), component, ComponentNode::id);
        return save(projectId, new ArchitectureModel(next, w.model().connections(), w.model().groups()), w.revision())
                .model().component(component.id()).orElseThrow();
    }

    @Override
    public void removeComponent(UUID projectId, UUID componentId) {
        Workspace w = load(projectId);
        List<ComponentNode> next = remove(w.model().components(), c -> c.id().equals(componentId), "Component", componentId);
        List<ConnectionEdge> edges = w.model().connections().stream()
                .filter(e -> !e.sourceId().equals(componentId) && !e.targetId().equals(componentId)).toList();
        save(projectId, new ArchitectureModel(next, edges, w.model().groups()), w.revision());
    }

    @Override
    public ConnectionEdge putConnection(UUID projectId, ConnectionEdge connection) {
        Workspace w = load(projectId);
        List<ConnectionEdge> next = put(w.model().connections(), connection, ConnectionEdge::id);
        save(projectId, new ArchitectureModel(w.model().components(), next, w.model().groups()), w.revision());
        return connection;
    }

    @Override
    public void removeConnection(UUID projectId, UUID connectionId) {
        Workspace w = load(projectId);
        List<ConnectionEdge> next = remove(w.model().connections(), e -> e.id().equals(connectionId), "Connection",
                connectionId);
        save(projectId, new ArchitectureModel(w.model().components(), next, w.model().groups()), w.revision());
    }

    private Workspace store(UUID projectId, ArchitectureModel model, Long revision) {
        return workspaces.replace(projectId, validate(model), revision, clock.instant());
    }

    /** The project is locked before its workspace, in the same order as a deletion, so that both never deadlock. */
    private Workspace change(UUID projectId, ArchitectureModel model, Long revision) {
        projects.getObject().touch(projectId);
        Workspace saved = store(projectId, model, revision);
        events.publishEvent(new ArchitectureSaved(projectId));
        return saved;
    }

    private static <T> List<T> put(List<T> source, T item, Function<T, UUID> id) {
        List<T> next = new ArrayList<>(source);
        for (int i = 0; i < next.size(); i++) {
            if (id.apply(next.get(i)).equals(id.apply(item))) {
                next.set(i, item);
                return next;
            }
        }
        next.add(item);
        return next;
    }

    private static <T> List<T> remove(List<T> source, Predicate<T> match, String resource, UUID id) {
        if (source.stream().noneMatch(match)) {
            throw DomainException.notFound(resource, id);
        }
        return source.stream().filter(match.negate()).toList();
    }
}
