package br.com.archstudio.simulation.infrastructure.adapter.out.persistence;

import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.Scenario;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.SimulationExecution;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.Status;
import br.com.archstudio.simulation.domain.model.ComponentState;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationResult.Event;
import br.com.archstudio.simulation.domain.model.SimulationResult.EventType;
import br.com.archstudio.simulation.domain.model.SimulationResult.Frame;
import br.com.archstudio.simulation.domain.model.SimulationResult.Summary;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class SimulationEntities {

    private SimulationEntities() {
    }

    @Entity(name = "SimulationScenario")
    @Table(name = "simulation_scenario")
    static class ScenarioEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public String name;
        @JdbcTypeCode(SqlTypes.JSON)
        public SimulationConfig config;
        public Instant createdAt;
        public Instant updatedAt;
        @Version
        @Column(name = "lock_version")
        public Long revision;
    }

    @Entity(name = "SimulationExecution")
    @Table(name = "simulation_execution")
    static class ExecutionEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public UUID snapshotId;
        public UUID versionId;
        public Integer versionNumber;
        public UUID scenarioId;
        public String name;
        @Enumerated(EnumType.STRING)
        public Status status;
        @JdbcTypeCode(SqlTypes.JSON)
        public SimulationConfig config;
        @JdbcTypeCode(SqlTypes.JSON)
        public Summary summary;
        @JdbcTypeCode(SqlTypes.JSON)
        public List<Frame> frames;
        public Long durationMs;
        public Instant createdAt;
    }

    @Entity(name = "SimulationEvent")
    @Table(name = "simulation_event")
    static class EventEntity {
        @Id
        public UUID id;
        public UUID executionId;
        public int sequence;
        public double atSecond;
        @Enumerated(EnumType.STRING)
        public EventType type;
        public UUID componentId;
        public UUID connectionId;
        @Enumerated(EnumType.STRING)
        public ComponentState fromState;
        @Enumerated(EnumType.STRING)
        public ComponentState toState;
        @JdbcTypeCode(SqlTypes.JSON)
        public Map<String, String> detail;
    }

    @Mapper
    interface SimulationMapper {
        SimulationExecution toDomain(ExecutionEntity entity);

        ExecutionEntity toEntity(SimulationExecution execution);

        Scenario toDomain(ScenarioEntity entity);

        @Mapping(target = "id", expression = "java(java.util.UUID.randomUUID())")
        @Mapping(target = "executionId", source = "executionId")
        @Mapping(target = "atSecond", source = "event.second")
        @Mapping(target = "fromState", source = "event.from")
        @Mapping(target = "toState", source = "event.to")
        @Mapping(target = "detail", expression = "java(java.util.Map.of(\"code\", event.detail()))")
        EventEntity toEntity(UUID executionId, Event event);

        @Mapping(target = "second", source = "atSecond")
        @Mapping(target = "from", source = "fromState")
        @Mapping(target = "to", source = "toState")
        @Mapping(target = "detail", expression = "java(entity.detail.getOrDefault(\"code\", \"\"))")
        Event toDomain(EventEntity entity);

        default SimulationConfig same(SimulationConfig value) {
            return value;
        }

        default Summary same(Summary value) {
            return value;
        }

        default Frame same(Frame value) {
            return value;
        }
    }
}
