package br.com.archstudio.exchange.application.usecase;

import br.com.archstudio.analysis.application.port.in.AnalyseArchitecture;
import br.com.archstudio.analysis.application.port.in.DescribeFindings;
import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.decision.application.port.in.ManageDecisions;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.designer.application.port.in.DesignArchitecture;
import br.com.archstudio.designer.domain.service.ModelCopier;
import br.com.archstudio.exchange.application.port.in.ExchangeArchitecture;
import br.com.archstudio.exchange.application.port.out.DocumentParser;
import br.com.archstudio.exchange.domain.model.ArchitectureDocument;
import br.com.archstudio.exchange.domain.model.ArchitectureDocument.Component;
import br.com.archstudio.exchange.domain.model.ArchitectureDocument.Connection;
import br.com.archstudio.exchange.domain.model.ArchitectureDocument.Metadata;
import br.com.archstudio.exchange.domain.service.MermaidRenderer;
import br.com.archstudio.exchange.domain.service.PlantUmlRenderer;
import br.com.archstudio.exchange.domain.service.SvgRenderer;
import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.project.application.port.in.ManageProjects.CreateProject;
import br.com.archstudio.project.domain.model.Project;
import br.com.archstudio.scoring.application.port.in.ScoreArchitecture;
import br.com.archstudio.scoring.domain.model.ArchitectureScore;
import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.application.port.Localization;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentCategory;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.service.MarkdownText;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional
class ExchangeService implements ExchangeArchitecture {

    private final ManageProjects projects;
    private final DesignArchitecture designer;
    private final ArchitectureSource source;
    private final AnalyseArchitecture analysis;
    private final DescribeFindings findings;
    private final ScoreArchitecture scoring;
    private final ManageDecisions decisions;
    private final DocumentParser parser;
    private final Localization localization;
    private final Clock clock;

    ExchangeService(ManageProjects projects, DesignArchitecture designer, ArchitectureSource source,
                    AnalyseArchitecture analysis, DescribeFindings findings, ScoreArchitecture scoring,
                    ManageDecisions decisions, DocumentParser parser, Localization localization, Clock clock) {
        this.projects = projects;
        this.designer = designer;
        this.source = source;
        this.analysis = analysis;
        this.findings = findings;
        this.scoring = scoring;
        this.decisions = decisions;
        this.parser = parser;
        this.localization = localization;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public ArchitectureDocument export(UUID projectId, UUID versionId) {
        Project p = projects.get(projectId);
        ArchitectureModel model = source.read(projectId, versionId);
        return new ArchitectureDocument(ArchitectureDocument.CURRENT_VERSION,
                new Metadata(p.name(), p.description(), p.category(), p.tags(), p.requirements(),
                        clock.instant().toString(), "ArchStudio"),
                model.components().stream().map(c -> new Component(c.id(), c.type(), c.name(), c.description(), c.x(), c.y(),
                        c.groupId(), c.properties())).toList(),
                model.connections().stream().map(e -> new Connection(e.id(), e.sourceId(), e.targetId(), e.protocol(),
                        e.async(), e.label(), e.properties())).toList(), model.groups());
    }

    @Override
    @Transactional(readOnly = true)
    public String export(UUID projectId, UUID versionId, TextFormat format) {
        Project project = projects.get(projectId);
        ArchitectureModel model = source.read(projectId, versionId);
        return switch (format) {
            case MERMAID -> new MermaidRenderer().render(project.name(), model);
            case PLANTUML -> new PlantUmlRenderer().render(project.name(), model);
            case SVG -> new SvgRenderer().render(project.name(), model);
            case MARKDOWN -> markdown(project, model);
        };
    }

    @Override
    public UUID importJson(String json) {
        ArchitectureDocument d = parser.parse(json);
        ArchitectureModel model = new ArchitectureModel(
                d.components().stream().map(c -> new ComponentNode(c.id(), c.type(), ComponentCategory.CUSTOM, c.name(),
                        c.description(), c.x(), c.y(), c.groupId(), c.properties())).toList(),
                d.connections().stream().map(e -> new ConnectionEdge(e.id(), e.sourceId(), e.targetId(), e.protocol(),
                        e.async() == null ? e.protocol().asyncByNature() : e.async(), e.label(), e.properties())).toList(),
                d.groups());
        // Checked with the original identifiers, so that errors refer to the file being imported.
        ArchitectureModel valid = designer.validate(model);
        Metadata m = d.metadata();
        Project project = projects.create(new CreateProject(m.name(), m.description(),
                m.category() == null || m.category().isBlank() ? "Imported" : m.category(), m.tags(), m.requirements(), null));
        designer.overwrite(project.id(), ModelCopier.withNewIds(valid));
        return project.id();
    }

    private String t(String key) {
        return localization.text("doc." + key);
    }

    private String markdown(Project project, ArchitectureModel model) {
        StringBuilder md = new StringBuilder("# ").append(MarkdownText.escape(project.name())).append("\n\n");
        if (!project.description().isBlank()) {
            md.append(MarkdownText.block(project.description())).append("\n\n");
        }
        if (!project.requirements().isBlank()) {
            md.append("## ").append(t("requirements")).append("\n\n").append(MarkdownText.block(project.requirements())).append("\n\n");
        }
        md.append("## ").append(t("diagram")).append("\n\n```mermaid\n")
                .append(new MermaidRenderer().render(project.name(), model).replace("```", "'''")).append("```\n\n");

        md.append("## ").append(t("components")).append("\n\n| ").append(t("name")).append(" | ").append(t("type"))
                .append(" | ").append(t("properties")).append(" |\n| --- | --- | --- |\n");
        for (ComponentNode c : model.components()) {
            md.append("| ").append(MarkdownText.escape(c.name())).append(" | ").append(c.type()).append(" | ")
                    .append(properties(c.properties())).append(" |\n");
        }
        md.append("\n## ").append(t("connections")).append("\n\n| ").append(t("source")).append(" | ").append(t("target"))
                .append(" | ").append(t("protocol")).append(" | ").append(t("properties")).append(" |\n| --- | --- | --- | --- |\n");
        Map<UUID, ComponentNode> nodes = model.componentsById();
        for (ConnectionEdge e : model.connections()) {
            md.append("| ").append(MarkdownText.escape(nodes.get(e.sourceId()).name())).append(" | ")
                    .append(MarkdownText.escape(nodes.get(e.targetId()).name())).append(" | ").append(e.protocol())
                    .append(e.async() ? " (async)" : "").append(" | ").append(properties(e.properties())).append(" |\n");
        }
        if (!model.hasNoComponents()) {
            assessment(md, analysis.evaluate(model));
        }
        List<DecisionRecord> adrs = decisions.search(project.id(), null, null);
        if (!adrs.isEmpty()) {
            md.append("\n## ").append(t("decisions")).append("\n\n");
            adrs.reversed().forEach(d -> md.append("- ADR-%04d: %s (%s)\n".formatted(d.number(),
                    MarkdownText.escape(d.title()), d.status())));
        }
        return md.toString();
    }

    private void assessment(StringBuilder md, AnalysisReport report) {
        ArchitectureScore score = scoring.score(report);
        md.append("\n## ").append(t("score")).append("\n\n**").append(score.overall()).append(" / 100** (")
                .append(t("coverage")).append(": ").append(score.coverage()).append("%)\n\n_").append(t("scoreNotice")).append("_\n");
        var described = report.findings().stream().filter(f -> f.status() != FindingStatus.INSUFFICIENT_INFORMATION)
                .map(findings::describe).toList();
        if (!described.isEmpty()) {
            md.append("\n## ").append(t("risks")).append("\n\n");
            described.forEach(f -> md.append("- **").append(f.severity()).append("** `").append(f.ruleId()).append("` ")
                    .append(MarkdownText.escape(f.message())).append(' ').append(f.recommendation()).append('\n'));
        }
    }

    private static String properties(Map<String, Object> properties) {
        return properties.entrySet().stream().map(e -> e.getKey() + "=" + MarkdownText.escape(String.valueOf(e.getValue())))
                .collect(Collectors.joining(", "));
    }
}
