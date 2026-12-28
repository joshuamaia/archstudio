package br.com.archstudio.analysis.infrastructure.adapter.out.persistence;

import br.com.archstudio.analysis.domain.model.AnalysisExecution;
import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.analysis.domain.model.GraphMetrics;
import br.com.archstudio.analysis.domain.model.RuleCategory;
import br.com.archstudio.analysis.domain.model.RuleConfiguration;
import br.com.archstudio.analysis.domain.model.RuleOutcome;
import br.com.archstudio.analysis.domain.model.Severity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class AnalysisEntities {

    private AnalysisEntities() {
    }

    @Entity(name = "AnalysisExecution")
    @Table(name = "analysis_execution")
    static class ExecutionEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public UUID snapshotId;
        public UUID versionId;
        public Integer versionNumber;
        public long durationMs;
        @JdbcTypeCode(SqlTypes.JSON)
        public GraphMetrics metrics;
        @JdbcTypeCode(SqlTypes.JSON)
        public List<RuleOutcome> ruleOutcomes;
        public Instant createdAt;
        @OneToMany(cascade = CascadeType.PERSIST, fetch = FetchType.LAZY)
        @JoinColumn(name = "execution_id", nullable = false, updatable = false)
        @OrderColumn(name = "position", nullable = false)
        @BatchSize(size = 50)
        public List<FindingEntity> findings = new ArrayList<>();
    }

    @Entity(name = "AnalysisFinding")
    @Table(name = "analysis_finding")
    static class FindingEntity {
        @Id
        public UUID id;
        public String ruleId;
        @Enumerated(EnumType.STRING)
        public RuleCategory category;
        @Enumerated(EnumType.STRING)
        public Severity severity;
        @Enumerated(EnumType.STRING)
        public FindingStatus status;
        @JdbcTypeCode(SqlTypes.JSON)
        public List<UUID> componentIds;
        @JdbcTypeCode(SqlTypes.JSON)
        public List<UUID> connectionIds;
        @JdbcTypeCode(SqlTypes.JSON)
        public Map<String, Object> evidence;
    }

    @Entity(name = "AnalysisRuleConfiguration")
    @Table(name = "analysis_rule_configuration")
    static class RuleConfigurationEntity {
        @Id
        public String ruleId;
        public boolean enabled;
        @Enumerated(EnumType.STRING)
        public Severity severityOverride;
        @JdbcTypeCode(SqlTypes.JSON)
        public Map<String, Double> parameters;
        public Instant updatedAt;
        @Version
        @Column(name = "lock_version")
        public Long revision;
    }

    @Mapper
    interface AnalysisMapper {
        @Mapping(target = "report.findings", source = "findings")
        @Mapping(target = "report.outcomes", source = "ruleOutcomes")
        @Mapping(target = "report.metrics", source = "metrics")
        AnalysisExecution toDomain(ExecutionEntity entity);

        Finding toDomain(FindingEntity entity);

        @Mapping(target = "findings", source = "report.findings")
        @Mapping(target = "ruleOutcomes", source = "report.outcomes")
        @Mapping(target = "metrics", source = "report.metrics")
        ExecutionEntity toEntity(AnalysisExecution execution);

        @Mapping(target = "id", expression = "java(java.util.UUID.randomUUID())")
        FindingEntity toEntity(Finding finding);

        RuleConfiguration toDomain(RuleConfigurationEntity entity);

        @Mapping(target = "updatedAt", ignore = true)
        @Mapping(target = "revision", ignore = true)
        void update(RuleConfiguration configuration, @MappingTarget RuleConfigurationEntity entity);
    }
}
