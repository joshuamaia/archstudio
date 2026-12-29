package br.com.archstudio.versioning.infrastructure.adapter.out.persistence;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.versioning.application.port.out.VersionRepository;
import br.com.archstudio.versioning.domain.model.ArchitectureVersion;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.mapstruct.Mapper;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class VersionPersistenceAdapter implements VersionRepository {

    @Entity(name = "ArchitectureSnapshot")
    @Table(name = "architecture_snapshot")
    @Immutable
    static class SnapshotEntity {
        @Id
        public UUID id;
        public UUID projectId;
        @Column(length = 64, columnDefinition = "char(64)")
        @JdbcTypeCode(SqlTypes.CHAR)
        public String hash;
        @JdbcTypeCode(SqlTypes.JSON)
        public ArchitectureModel model;
        public int componentCount;
        public Instant createdAt;
    }

    @Entity(name = "ArchitectureVersion")
    @Table(name = "architecture_version")
    @Immutable
    static class VersionEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public int number;
        public String name;
        @Column(columnDefinition = "text")
        public String description;
        public UUID snapshotId;
        public Integer restoredFrom;
        public Instant createdAt;
        @Formula("(select s.component_count from architecture_snapshot s where s.id = snapshot_id)")
        public Integer componentCount;
    }

    @Mapper
    interface VersionMapper {
        ArchitectureVersion toDomain(VersionEntity entity);

        VersionEntity toEntity(ArchitectureVersion version);
    }

    private final EntityManager em;
    private final VersionMapper mapper;

    VersionPersistenceAdapter(EntityManager em, VersionMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public UUID storeSnapshot(UUID projectId, String hash, ArchitectureModel model, Instant now) {
        return em.createQuery("select s.id from ArchitectureSnapshot s where s.projectId = :project and s.hash = :hash", UUID.class)
                .setParameter("project", projectId).setParameter("hash", hash).getResultStream().findFirst().orElseGet(() -> {
                    SnapshotEntity entity = new SnapshotEntity();
                    entity.id = UUID.randomUUID();
                    entity.projectId = projectId;
                    entity.hash = hash;
                    entity.model = model;
                    entity.componentCount = model.components().size();
                    entity.createdAt = now;
                    em.persist(entity);
                    em.flush();
                    return entity.id;
                });
    }

    @Override
    public Optional<StoredSnapshot> snapshot(UUID snapshotId) {
        return Optional.ofNullable(em.find(SnapshotEntity.class, snapshotId))
                .map(e -> new StoredSnapshot(e.id, e.hash, e.model));
    }

    @Override
    public Optional<StoredSnapshot> snapshot(UUID projectId, UUID snapshotId) {
        return Optional.ofNullable(em.find(SnapshotEntity.class, snapshotId)).filter(e -> e.projectId.equals(projectId))
                .map(e -> new StoredSnapshot(e.id, e.hash, e.model));
    }

    @Override
    public void insert(ArchitectureVersion version) {
        em.persist(mapper.toEntity(version));
        em.flush();
    }

    @Override
    public List<ArchitectureVersion> findByProject(UUID projectId) {
        return em.createQuery("from ArchitectureVersion where projectId = :id order by number desc", VersionEntity.class)
                .setParameter("id", projectId).setMaxResults(200).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public Optional<ArchitectureVersion> find(UUID projectId, UUID versionId) {
        return Optional.ofNullable(em.find(VersionEntity.class, versionId)).filter(e -> e.projectId.equals(projectId))
                .map(mapper::toDomain);
    }
}
