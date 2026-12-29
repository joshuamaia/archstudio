package br.com.archstudio.demo;

import br.com.archstudio.analysis.application.port.in.AnalyseArchitecture;
import br.com.archstudio.catalog.application.usecase.CatalogService;
import br.com.archstudio.decision.application.port.in.ManageDecisions;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionRecord.Alternative;
import br.com.archstudio.decision.domain.model.DecisionRecord.Content;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.designer.application.port.in.DesignArchitecture;
import br.com.archstudio.designer.domain.model.Workspace;
import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.project.application.port.in.ManageProjects.CreateProject;
import br.com.archstudio.project.domain.model.Project;
import br.com.archstudio.shared.application.port.SettingsStore;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.infrastructure.configuration.ArchStudioProperties;
import br.com.archstudio.versioning.application.port.in.ManageVersions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Loads the catalogue on every start and, only once, a few sample projects built through the public use cases. */
@Component
class DemoDataSeeder implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final String MARKER = "demo-data";

    private final CatalogService catalog;
    private final ManageProjects projects;
    private final DesignArchitecture designer;
    private final ManageVersions versions;
    private final AnalyseArchitecture analysis;
    private final ManageDecisions decisions;
    private final SettingsStore settings;
    private final TransactionTemplate transaction;
    private final boolean enabled;

    DemoDataSeeder(CatalogService catalog, ManageProjects projects, DesignArchitecture designer, ManageVersions versions,
                   AnalyseArchitecture analysis, ManageDecisions decisions, SettingsStore settings,
                   TransactionTemplate transaction, ArchStudioProperties properties) {
        this.catalog = catalog;
        this.projects = projects;
        this.designer = designer;
        this.versions = versions;
        this.analysis = analysis;
        this.decisions = decisions;
        this.settings = settings;
        this.transaction = transaction;
        this.enabled = properties.demoData();
    }

    @Override
    public void run(ApplicationArguments args) {
        catalog.synchronise();
        if (enabled && settings.get(MARKER, Map.class).isEmpty()) {
            transaction.executeWithoutResult(status -> {
                seed();
                settings.put(MARKER, Map.of("loaded", true));
            });
            LOG.info("Demonstration projects created");
        }
    }

    private void seed() {
        Project store = project("Aurora Store", "Sample e-commerce platform with catalogue, checkout and fulfilment.",
                "E-commerce", List.of("retail", "kafka", "sample"), "10,000 concurrent users during campaigns. "
                        + "Checkout available 99.9% of the time. Payment through an external provider.", "ecommerce");
        price(store.id());
        projects.setFavorite(store.id(), true);
        publish(store.id(), "Initial architecture");

        Project docs = project("Paperless Archive", "Sample document processing pipeline with OCR and full-text search.",
                "Document processing", List.of("ocr", "rabbitmq", "sample"), "Process 200,000 pages per day.",
                "document-processing");
        publish(docs.id(), "Initial architecture");

        Project legacy = project("Legacy Orders", "Sample with deliberate problems, evolved in a second version.",
                "Modernisation", List.of("antipattern", "sample"), "Reduce incidents without rewriting everything.",
                "distributed-monolith");
        price(legacy.id());
        publish(legacy.id(), "As found");
        improve(legacy.id());
        publish(legacy.id(), "First improvements");

        List<UUID> database = designer.load(legacy.id()).model().components().stream()
                .filter(c -> c.isType("MYSQL")).map(ComponentNode::id).toList();
        var saved = decisions.create(legacy.id(), new ManageDecisions.SaveDecision(new DecisionRecord.Edition("Break the synchronous cycle between services",
                DecisionStatus.PROPOSED, new Content("Orders, Billing, Stock and Pricing call each other in a closed loop.",
                "A failure in any service reaches all the others and none can be deployed alone.",
                "Keep the current public API. No downtime.",
                List.of(new Alternative("Publish an event when a price changes", "Orders keeps a local copy of prices."),
                        new Alternative("Merge the four services", "Simplest option, but it needs coordination between teams.")),
                "Remove the call from Pricing to Orders and let Orders hold the data it needs.",
                "It is the smallest change that makes the dependency graph acyclic.",
                List.of("Pricing can be deployed independently"), List.of("Prices may be a few seconds old in Orders"),
                "Autonomy in exchange for eventual consistency."), database, List.of(), null, null), "", 0), false);
        decisions.update(legacy.id(), saved.id(), new ManageDecisions.SaveDecision(new DecisionRecord.Edition(saved.title(),
                DecisionStatus.ACCEPTED, saved.content(), saved.componentIds(), List.of(), null, saved.governance()), "", saved.revision()));
    }

    private Project project(String name, String description, String category, List<String> tags, String requirements,
                            String template) {
        return projects.create(new CreateProject(name, description, category, tags, requirements, template));
    }

    private void publish(UUID projectId, String name) {
        var version = versions.publish(projectId, name, "");
        analysis.run(projectId, version.id(), (rule, completed, total) -> { });
    }

    /** Fictitious prices, clearly not tied to any provider. */
    private void price(UUID projectId) {
        change(projectId, c -> switch (c.category()) {
            case APPLICATION -> c.isType("WEB_APPLICATION", "MOBILE_APPLICATION", "EXTERNAL_API") ? Map.of() : Map.of("costPerHour", 0.05);
            case DATA -> Map.of("costPerHour", 0.12, "storageGb", 200, "costPerGbMonth", 0.1);
            case MESSAGING -> Map.of("costPerHour", 0.08);
            case INFRASTRUCTURE, SECURITY -> Map.of("costPerHour", 0.03);
            default -> Map.of("costPerHour", 0.02);
        }, e -> Map.of(), e -> true);
    }

    private void improve(UUID projectId) {
        Map<UUID, ComponentNode> nodes = designer.load(projectId).model().componentsById();
        change(projectId, c -> c.isType("MICROSERVICE") ? Map.of("replicas", 2, "circuitBreaker", true, "retry", true,
                        "authentication", "OAUTH2", "healthCheck", true)
                        : c.isType("MYSQL") ? Map.of("replicas", 2, "backup", true, "recoveryStrategy", "FAILOVER",
                        "encryptionAtRest", true, "authentication", "BASIC") : Map.of(),
                e -> Map.of("timeoutMs", 1500, "encrypted", true, "retryAttempts", 1),
                e -> !(nodes.get(e.sourceId()).name().equals("Pricing") && nodes.get(e.targetId()).name().equals("Orders")));
    }

    private void change(UUID projectId, java.util.function.Function<ComponentNode, Map<String, Object>> components,
                        java.util.function.Function<ConnectionEdge, Map<String, Object>> connections,
                        java.util.function.Predicate<ConnectionEdge> keep) {
        Workspace w = designer.load(projectId);
        designer.save(projectId, new ArchitectureModel(
                w.model().components().stream().map(c -> new ComponentNode(c.id(), c.type(), c.category(), c.name(),
                        c.description(), c.x(), c.y(), c.groupId(), merge(c.properties(), components.apply(c)))).toList(),
                w.model().connections().stream().filter(keep).map(e -> new ConnectionEdge(e.id(), e.sourceId(), e.targetId(),
                        e.protocol(), e.async(), e.label(), merge(e.properties(), connections.apply(e)))).toList(),
                w.model().groups()), w.revision());
    }

    private static Map<String, Object> merge(Map<String, Object> base, Map<String, Object> extra) {
        Map<String, Object> merged = new HashMap<>(base);
        merged.putAll(extra);
        return merged;
    }
}
