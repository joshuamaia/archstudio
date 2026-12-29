package br.com.archstudio.resilience.application.usecase;

import br.com.archstudio.resilience.application.port.in.StudyResilience.ImpactComparison;
import br.com.archstudio.resilience.application.port.in.StudyResilience.Side;
import br.com.archstudio.resilience.domain.model.BlastRadius;
import br.com.archstudio.shared.application.port.Localization;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.service.MarkdownText;
import br.com.archstudio.simulation.domain.model.SimulationResult.Summary;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Markdown reports of simulated failures, in the language of the request. */
@Component
class ReportWriter {

    private final Localization localization;

    ReportWriter(Localization localization) {
        this.localization = localization;
    }

    String impact(String name, Summary summary, BlastRadius impact, ArchitectureModel model) {
        Map<UUID, String> names = new HashMap<>(impact.names());
        model.connections().forEach(e -> names.put(e.id(), impact.names().get(e.sourceId()) + " → " + impact.names().get(e.targetId())));
        StringBuilder md = new StringBuilder("# ").append(MarkdownText.escape(name)).append("\n\n_").append(t("notice")).append("_\n\n");
        line(md, t("origin"), names(impact.originIds(), names) + names(impact.originConnections(), names));
        line(md, t("impacted"), impact.impactedShare() + "%");
        line(md, t("direct"), names(impact.directIds(), names));
        line(md, t("indirect"), names(impact.indirectIds(), names));
        line(md, t("availability"), summary.availability() + "%");
        section(md, "flows", impact.flows(), f -> "%s: %s".formatted(MarkdownText.escape(f.name()), t("level." + f.level())));
        section(md, "paths", impact.paths(), p -> p.stream().map(names::get).map(MarkdownText::escape).collect(Collectors.joining(" → ")));
        section(md, "protections", impact.protections(), p -> "%s — %s (%s)".formatted(t("pattern." + p.pattern()),
                MarkdownText.escape(names.getOrDefault(p.targetId(), "?")), t(p.acted() ? "acted" : "idle")));
        section(md, "risks", impact.risks(), r -> t("risk." + r.type()) + (r.componentIds().isEmpty()
                ? r.value() == null ? "" : ": " + Math.round(r.value()) : ": " + names(r.componentIds(), names)));
        section(md, "recommendations", impact.recommendations(), r -> "%s — %s. %s".formatted(
                t("pattern." + r.policy().pattern()), MarkdownText.escape(names.getOrDefault(r.policy().targetId(), "?")),
                t("reason." + r.reason())));
        return md.toString();
    }

    String comparison(ImpactComparison c) {
        StringBuilder md = new StringBuilder("# ").append(MarkdownText.escape(c.name())).append("\n\n_").append(t("notice"))
                .append("_\n\n| | A | B |\n| --- | --- | --- |\n");
        row(md, c, t("architecture"), s -> (s.versionNumber() == null ? t("working") : "v" + s.versionNumber())
                + (s.variant().withoutMechanisms() ? ", " + t("without") : "")
                + (s.variant().policies().isEmpty() ? "" : ", +" + s.variant().policies().size()));
        row(md, c, t("availability"), s -> s.summary().availability() + "%");
        row(md, c, t("impacted"), s -> s.impact().impactedShare() + "%");
        row(md, c, t("flowsDown"), s -> String.valueOf(s.impact().flows().stream().filter(BlastRadius.Flow::compromised).count()));
        row(md, c, t("resilience"), s -> String.valueOf(s.indicators().resilience()));
        row(md, c, t("tolerance"), s -> String.valueOf(s.indicators().faultTolerance()));
        row(md, c, t("redundancy"), s -> String.valueOf(s.indicators().redundancy()));
        md.append("\n## ").append(t("components")).append("\n\n| | A | B |\n| --- | --- | --- |\n");
        Map<UUID, String> names = new HashMap<>(c.left().impact().names());
        names.putAll(c.right().impact().names());
        names.forEach((id, name) -> {
            var left = c.left().impact().levels().get(id);
            var right = c.right().impact().levels().get(id);
            if (left != right) {
                md.append("| ").append(MarkdownText.escape(name)).append(" | ").append(left == null ? "—" : t("level." + left))
                        .append(" | ").append(right == null ? "—" : t("level." + right)).append(" |\n");
            }
        });
        return md.toString();
    }

    private static void row(StringBuilder md, ImpactComparison c, String label, Function<Side, String> value) {
        md.append("| ").append(label).append(" | ").append(value.apply(c.left())).append(" | ").append(value.apply(c.right())).append(" |\n");
    }

    private static void line(StringBuilder md, String label, String value) {
        md.append("- **").append(label).append("**: ").append(value.isEmpty() ? "—" : value).append('\n');
    }

    private <T> void section(StringBuilder md, String key, List<T> items, Function<T, String> text) {
        if (!items.isEmpty()) {
            md.append("\n## ").append(t(key)).append("\n\n");
            items.forEach(i -> md.append("- ").append(text.apply(i)).append('\n'));
        }
    }

    private static String names(Collection<UUID> ids, Map<UUID, String> names) {
        return ids.stream().map(id -> MarkdownText.escape(names.getOrDefault(id, "?"))).collect(Collectors.joining(", "));
    }

    private String t(String key) {
        return localization.text("resilience." + key);
    }
}
