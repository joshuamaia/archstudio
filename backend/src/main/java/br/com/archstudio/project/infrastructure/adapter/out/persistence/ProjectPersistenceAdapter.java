package br.com.archstudio.project.infrastructure.adapter.out.persistence;

import br.com.archstudio.project.application.port.in.ManageProjects.ProjectSearch;
import br.com.archstudio.project.application.port.out.ProjectRepository;
import br.com.archstudio.project.domain.model.Project;
import br.com.archstudio.shared.application.PageResult;
import br.com.archstudio.shared.domain.exception.DomainException;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
class ProjectPersistenceAdapter implements ProjectRepository {

    private static final Set<String> SORTABLE = Set.of("name", "createdAt", "updatedAt", "category", "status");

    private final ProjectJpaRepository repository;
    private final ProjectEntityMapper mapper;
    private final EntityManager entityManager;

    ProjectPersistenceAdapter(ProjectJpaRepository repository, ProjectEntityMapper mapper, EntityManager entityManager) {
        this.repository = repository;
        this.mapper = mapper;
        this.entityManager = entityManager;
    }

    @Override
    public Project insert(Project project) {
        ProjectEntity entity = mapper.toEntity(project);
        entityManager.persist(entity);
        entityManager.flush();
        return mapper.toDomain(entity);
    }

    @Override
    public Project update(Project project) {
        ProjectEntity entity = repository.findById(project.id())
                .orElseThrow(() -> DomainException.notFound("Project", project.id()));
        if (entity.revision != project.revision()) {
            throw DomainException.conflict("stale-revision", "The project was changed by another operation");
        }
        mapper.update(project, entity);
        return mapper.toDomain(repository.saveAndFlush(entity));
    }

    @Override
    public Optional<Project> find(UUID id) {
        return repository.findById(id).map(mapper::toDomain);
    }

    @Override
    public PageResult<Project> search(ProjectSearch s) {
        List<Specification<ProjectEntity>> filters = new ArrayList<>();
        if (s.text() != null && !s.text().isBlank()) {
            String like = "%" + s.text().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            filters.add((root, q, cb) -> cb.or(cb.like(cb.lower(root.get("name")), like, '\\'),
                    cb.like(cb.lower(root.get("description")), like, '\\')));
        }
        if (s.status() != null) {
            filters.add((root, q, cb) -> cb.equal(root.get("status"), s.status()));
        }
        if (s.category() != null && !s.category().isBlank()) {
            filters.add((root, q, cb) -> cb.equal(root.get("category"), s.category()));
        }
        if (s.favorite() != null) {
            filters.add((root, q, cb) -> cb.equal(root.get("favorite"), s.favorite()));
        }
        if (s.tag() != null && !s.tag().isBlank()) {
            filters.add((root, q, cb) -> cb.isTrue(
                    cb.function("jsonb_exists", Boolean.class, root.get("tags"), cb.literal(s.tag()))));
        }
        String sort = SORTABLE.contains(s.sort()) ? s.sort() : "updatedAt";
        Sort order = Sort.by(s.descending() ? Sort.Direction.DESC : Sort.Direction.ASC, sort).and(Sort.by("id"));
        var page = repository.findAll(Specification.allOf(filters), PageRequest.of(s.page(), s.size(), order));
        return new PageResult<>(page.map(mapper::toDomain).getContent(), s.page(), s.size(), page.getTotalElements());
    }

    @Override
    public void delete(UUID id) {
        repository.deleteById(id);
        repository.flush();
    }

    @Override
    public void touch(UUID id, Instant now) {
        repository.touch(id, now);
    }

    @Override
    public int incrementVersion(UUID id, Instant now) {
        Integer number = repository.incrementVersion(id, now);
        if (number == null) {
            throw DomainException.notFound("Project", id);
        }
        entityManager.clear();
        return number;
    }
}
