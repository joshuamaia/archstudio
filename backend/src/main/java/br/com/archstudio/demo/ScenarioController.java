package br.com.archstudio.demo;

import br.com.archstudio.analysis.application.port.in.AnalyseArchitecture;
import br.com.archstudio.decision.application.port.in.ManageDecisions;
import br.com.archstudio.decision.application.port.in.ManageDecisions.SaveDecision;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionRecord.Edition;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.demo.ScenarioLibrary.Scenario;
import br.com.archstudio.demo.ScenarioLibrary.Summary;
import br.com.archstudio.designer.application.port.in.DesignArchitecture;
import br.com.archstudio.governance.application.port.in.GovernDecisions;
import br.com.archstudio.governance.domain.model.ReviewAlert.Source;
import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.project.application.port.in.ManageProjects.CreateProject;
import br.com.archstudio.shared.application.port.Localization;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.RunSimulation;
import br.com.archstudio.simulation.domain.model.SimulationResult;
import br.com.archstudio.simulation.domain.service.SimulationEngine;
import br.com.archstudio.versioning.application.port.in.ManageVersions;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Demonstration projects on demand. They use the same operations as a person, so they can be edited and repeated. */
@RestController
@RequestMapping("/api/v1/demo-scenarios")
@Tag(name = "Demonstration scenarios")
class ScenarioController {

    private static final SimulationEngine.Observer SILENT = new SimulationEngine.Observer() {
        @Override
        public void frame(SimulationResult.Frame frame, List<SimulationResult.Event> events) {
            // The result is stored; nobody is watching it live.
        }

        @Override
        public boolean cancelled() {
            return false;
        }
    };

    record Created(UUID projectId) {
    }

    private final ScenarioLibrary library;
    private final ManageProjects projects;
    private final DesignArchitecture designer;
    private final ManageVersions versions;
    private final ManageDecisions decisions;
    private final AnalyseArchitecture analysis;
    private final SimulateArchitecture simulations;
    private final GovernDecisions governance;
    private final Localization localization;
    private final Clock clock;

    ScenarioController(ScenarioLibrary library, ManageProjects projects, DesignArchitecture designer, ManageVersions versions,
                       ManageDecisions decisions, AnalyseArchitecture analysis, SimulateArchitecture simulations,
                       GovernDecisions governance, Localization localization, Clock clock) {
        this.library = library;
        this.projects = projects;
        this.designer = designer;
        this.versions = versions;
        this.decisions = decisions;
        this.analysis = analysis;
        this.simulations = simulations;
        this.governance = governance;
        this.localization = localization;
        this.clock = clock;
    }

    private String language() {
        return localization.language().name().toLowerCase(Locale.ROOT);
    }

    @GetMapping
    List<Summary> list() {
        return library.list(language());
    }

    /** Creates the project in the language of the request, with versions, decisions and one simulation. */
    @PostMapping("/{id}")
    @ResponseStatus(HttpStatus.CREATED)
    Created create(@PathVariable String id) {
        if (!library.contains(id)) {
            throw DomainException.notFound("Scenario", id);
        }
        Scenario s = library.build(id, language(), LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC));
        UUID project = projects.create(new CreateProject(s.summary().name(), s.summary().description() + "\n\n" + s.summary().hint(),
                localization.text("demo.category"), List.of("demo"), "", null)).id();
        try {
            fill(project, s);
        } catch (RuntimeException e) {
            projects.delete(project); // Never leaves half of a demonstration behind.
            throw e;
        }
        return new Created(project);
    }

    private void fill(UUID project, Scenario s) {
        designer.overwrite(project, s.model());
        UUID reference = versions.publish(project, localization.text("demo.version"), "").id();
        for (Edition edition : s.decisions()) {
            DecisionRecord proposed = decisions.create(project, new SaveDecision(edition, "", 0), false);
            decisions.update(project, proposed.id(), new SaveDecision(new Edition(proposed.title(), DecisionStatus.ACCEPTED,
                    proposed.content(), proposed.componentIds(), List.of(), reference, proposed.governance()), "", proposed.revision()));
        }
        governance.evaluate(project, Source.PUBLISH);
        if (s.evolved() != null) {
            designer.overwrite(project, s.evolved());
            versions.publish(project, s.evolutionName(), "");
            governance.evaluate(project, Source.PUBLISH);
        }
        analysis.run(project, null, (rule, completed, total) -> { });
        var scenario = simulations.saveScenario(project, null, s.simulationName(), s.simulation(), 0);
        simulations.run(new RunSimulation(project, null, scenario.id(), s.simulationName(), s.simulation()), started -> { }, SILENT);
    }
}
