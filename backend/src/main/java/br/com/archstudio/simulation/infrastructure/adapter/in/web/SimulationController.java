package br.com.archstudio.simulation.infrastructure.adapter.in.web;

import br.com.archstudio.shared.infrastructure.web.SseTasks;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.RunSimulation;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.Scenario;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.SimulationExecution;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationResult.Event;
import br.com.archstudio.simulation.domain.model.SimulationResult.Frame;
import br.com.archstudio.simulation.domain.service.SimulationEngine;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/simulations")
@Tag(name = "Simulation")
class SimulationController {

    record RunRequest(@NotBlank @Size(max = 120) String name, UUID versionId, UUID scenarioId,
                      @NotNull SimulationConfig config) {
        RunSimulation toCommand(UUID projectId) {
            return new RunSimulation(projectId, versionId, scenarioId, name.strip(), config);
        }
    }

    record ScenarioRequest(@NotBlank @Size(max = 120) String name, @NotNull SimulationConfig config, long revision) {
    }

    record FrameMessage(Frame frame, List<Event> events) {
    }

    record Comparison(SimulationExecution left, SimulationExecution right) {
    }

    private final SimulateArchitecture simulations;
    private final SseTasks tasks;

    SimulationController(SimulateArchitecture simulations, SseTasks tasks) {
        this.simulations = simulations;
        this.tasks = tasks;
    }

    /**
     * Runs a simulation and streams it: one {@code started} event, one {@code frame} event per sampled instant and a
     * final {@code completed} event. Closing the connection cancels the run.
     */
    @PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter run(@PathVariable UUID projectId, @Valid @RequestBody RunRequest request) {
        return tasks.start(Duration.ofMinutes(2), channel -> {
            SimulationExecution done = simulations.run(request.toCommand(projectId),
                    started -> channel.send("started", started), new SimulationEngine.Observer() {
                        @Override
                        public void frame(Frame frame, List<Event> events) {
                            channel.send("frame", new FrameMessage(frame, events));
                        }

                        @Override
                        public boolean cancelled() {
                            return channel.cancelled();
                        }
                    });
            // Frames were already sent one by one.
            channel.send("completed", done.finished(done.status(), done.summary(), null, done.durationMs()));
        });
    }

    @PostMapping("/{id}/cancel")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void cancel(@PathVariable UUID projectId, @PathVariable UUID id) {
        simulations.cancel(projectId, id);
    }

    @GetMapping
    List<SimulationExecution> history(@PathVariable UUID projectId, @RequestParam(defaultValue = "20") int limit) {
        return simulations.history(projectId, Math.clamp(limit, 1, 100));
    }

    @GetMapping("/{id}")
    SimulationExecution get(@PathVariable UUID projectId, @PathVariable UUID id) {
        return simulations.get(projectId, id);
    }

    @GetMapping("/{id}/events")
    List<Event> events(@PathVariable UUID projectId, @PathVariable UUID id) {
        return simulations.events(projectId, id);
    }

    @GetMapping("/compare")
    Comparison compare(@PathVariable UUID projectId, @RequestParam UUID left, @RequestParam UUID right) {
        return new Comparison(simulations.get(projectId, left), simulations.get(projectId, right));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID projectId, @PathVariable UUID id) {
        simulations.delete(projectId, id);
    }

    @GetMapping("/scenarios")
    List<Scenario> scenarios(@PathVariable UUID projectId) {
        return simulations.scenarios(projectId);
    }

    @PostMapping("/scenarios")
    @ResponseStatus(HttpStatus.CREATED)
    Scenario createScenario(@PathVariable UUID projectId, @Valid @RequestBody ScenarioRequest request) {
        return simulations.saveScenario(projectId, null, request.name(), request.config(), 0);
    }

    @PutMapping("/scenarios/{id}")
    Scenario updateScenario(@PathVariable UUID projectId, @PathVariable UUID id, @Valid @RequestBody ScenarioRequest request) {
        return simulations.saveScenario(projectId, id, request.name(), request.config(), request.revision());
    }

    @DeleteMapping("/scenarios/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteScenario(@PathVariable UUID projectId, @PathVariable UUID id) {
        simulations.deleteScenario(projectId, id);
    }
}
