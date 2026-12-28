package br.com.archstudio.project.infrastructure.adapter.out.persistence;

import br.com.archstudio.project.domain.model.ProjectStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity(name = "ArchitectureProject")
@Table(name = "architecture_project")
class ProjectEntity {
    @Id
    public UUID id;
    public String name;
    @Column(columnDefinition = "text")
    public String description;
    public String category;
    @JdbcTypeCode(SqlTypes.JSON)
    public List<String> tags;
    @Column(columnDefinition = "text")
    public String requirements;
    @Enumerated(EnumType.STRING)
    public ProjectStatus status;
    public boolean favorite;
    public int currentVersion;
    public String templateId;
    public Instant createdAt;
    public Instant updatedAt;
    @Version
    @Column(name = "lock_version")
    public Long revision;
}
