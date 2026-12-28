package br.com.archstudio.project.infrastructure.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.UUID;

interface ProjectJpaRepository extends JpaRepository<ProjectEntity, UUID>, JpaSpecificationExecutor<ProjectEntity> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ArchitectureProject p set p.updatedAt = :now where p.id = :id")
    int touch(UUID id, Instant now);

    @Query(value = """
            update architecture_project set current_version = current_version + 1, updated_at = :now
            where id = :id returning current_version""", nativeQuery = true)
    Integer incrementVersion(UUID id, Instant now);
}
