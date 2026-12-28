package br.com.archstudio.exchange.domain.service;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentCategory;
import br.com.archstudio.shared.domain.model.ComponentGroup;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Self-contained SVG that keeps the positions of the canvas. Has no scripts, links or external references. */
public final class SvgRenderer implements DiagramRenderer {

    static final double WIDTH = 190;
    static final double HEIGHT = 64;
    private static final double MARGIN = 48;
    private static final int MAX_NAME = 24;
    private static final Map<ComponentCategory, String> COLORS = Map.of(
            ComponentCategory.APPLICATION, "#2457d6", ComponentCategory.INFRASTRUCTURE, "#5b6b7f",
            ComponentCategory.DATA, "#0f7a62", ComponentCategory.MESSAGING, "#b4540a",
            ComponentCategory.SECURITY, "#b3263e", ComponentCategory.OBSERVABILITY, "#7a4cc2",
            ComponentCategory.AI, "#a3277f", ComponentCategory.CUSTOM, "#4d5a2c");

    @Override
    public String render(String title, ArchitectureModel model) {
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (ComponentNode c : model.components()) {
            minX = Math.min(minX, c.x());
            minY = Math.min(minY, c.y());
            maxX = Math.max(maxX, c.x() + WIDTH);
            maxY = Math.max(maxY, c.y() + HEIGHT);
        }
        for (ComponentGroup g : model.groups()) {
            minX = Math.min(minX, g.x());
            minY = Math.min(minY, g.y());
            maxX = Math.max(maxX, g.x() + g.width());
            maxY = Math.max(maxY, g.y() + g.height());
        }
        if (model.components().isEmpty() && model.groups().isEmpty()) {
            minX = minY = 0;
            maxX = 320;
            maxY = 80;
        }
        double left = minX - MARGIN;
        double top = minY - MARGIN - 28;
        double width = maxX - minX + 2 * MARGIN;
        double height = maxY - minY + 2 * MARGIN + 28;

        StringBuilder out = new StringBuilder();
        line(out, "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"%s %s %s %s\" width=\"%s\" height=\"%s\" role=\"img\" font-family=\"Archivo, Segoe UI, Helvetica, Arial, sans-serif\">",
                n(left), n(top), n(width), n(height), n(width), n(height));
        line(out, "<title>%s</title>", xml(title));
        line(out, "<defs><marker id=\"arrow\" viewBox=\"0 0 10 10\" refX=\"9\" refY=\"5\" markerWidth=\"7\" markerHeight=\"7\" orient=\"auto-start-reverse\"><path d=\"M0 0L10 5L0 10z\" fill=\"#45566b\"/></marker></defs>");
        line(out, "<rect x=\"%s\" y=\"%s\" width=\"%s\" height=\"%s\" fill=\"#f3f6f9\"/>", n(left), n(top), n(width), n(height));
        line(out, "<text x=\"%s\" y=\"%s\" font-size=\"18\" font-weight=\"700\" fill=\"#14202e\">%s</text>",
                n(left + 20), n(top + 30), xml(title));
        for (ComponentGroup g : model.groups()) {
            line(out, "<rect x=\"%s\" y=\"%s\" width=\"%s\" height=\"%s\" rx=\"6\" fill=\"#e4ebf2\" stroke=\"#93a4b8\" stroke-dasharray=\"6 4\"/>",
                    n(g.x()), n(g.y()), n(g.width()), n(g.height()));
            line(out, "<text x=\"%s\" y=\"%s\" font-size=\"12\" font-weight=\"600\" fill=\"#45566b\">%s</text>",
                    n(g.x() + 12), n(g.y() + 20), xml(g.name()));
        }
        Map<UUID, ComponentNode> nodes = model.componentsById();
        for (ConnectionEdge e : model.connections()) {
            edge(out, e, nodes.get(e.sourceId()), nodes.get(e.targetId()));
        }
        model.components().forEach(c -> node(out, c));
        return out.append("</svg>\n").toString();
    }

    private static void edge(StringBuilder out, ConnectionEdge e, ComponentNode s, ComponentNode t) {
        boolean forward = t.x() >= s.x() + WIDTH;
        boolean backward = s.x() >= t.x() + WIDTH;
        double x1;
        double y1;
        double x2;
        double y2;
        String path;
        if (forward || backward) {
            x1 = forward ? s.x() + WIDTH : s.x();
            x2 = forward ? t.x() : t.x() + WIDTH;
            y1 = s.y() + HEIGHT / 2;
            y2 = t.y() + HEIGHT / 2;
            double bend = (x2 - x1) / 2;
            path = "M%s %sC%s %s %s %s %s %s".formatted(n(x1), n(y1), n(x1 + bend), n(y1), n(x2 - bend), n(y2), n(x2), n(y2));
        } else {
            boolean down = t.y() >= s.y();
            x1 = s.x() + WIDTH / 2;
            x2 = t.x() + WIDTH / 2;
            y1 = down ? s.y() + HEIGHT : s.y();
            y2 = down ? t.y() : t.y() + HEIGHT;
            double bend = (y2 - y1) / 2;
            path = "M%s %sC%s %s %s %s %s %s".formatted(n(x1), n(y1), n(x1), n(y1 + bend), n(x2), n(y2 - bend), n(x2), n(y2));
        }
        line(out, "<path d=\"%s\" fill=\"none\" stroke=\"#45566b\" stroke-width=\"1.5\"%s marker-end=\"url(#arrow)\"/>",
                path, e.async() ? " stroke-dasharray=\"5 4\"" : "");
        String label = e.label().isBlank() ? e.protocol().name() : e.protocol() + " · " + shorten(e.label());
        line(out, "<text x=\"%s\" y=\"%s\" font-size=\"10\" text-anchor=\"middle\" fill=\"#45566b\" stroke=\"#f3f6f9\" stroke-width=\"3\" paint-order=\"stroke\">%s</text>",
                n((x1 + x2) / 2), n((y1 + y2) / 2 - 4), xml(label));
    }

    private static void node(StringBuilder out, ComponentNode c) {
        String color = COLORS.get(c.category());
        line(out, "<g><title>%s</title><rect x=\"%s\" y=\"%s\" width=\"%s\" height=\"%s\" rx=\"4\" fill=\"#ffffff\" stroke=\"%s\" stroke-width=\"1.5\"/>",
                xml(c.name()), n(c.x()), n(c.y()), n(WIDTH), n(HEIGHT), color);
        line(out, "<rect x=\"%s\" y=\"%s\" width=\"5\" height=\"%s\" fill=\"%s\"/>", n(c.x()), n(c.y()), n(HEIGHT), color);
        line(out, "<text x=\"%s\" y=\"%s\" font-size=\"13\" font-weight=\"600\" fill=\"#14202e\">%s</text>",
                n(c.x() + 16), n(c.y() + 28), xml(shorten(c.name())));
        String replicas = c.number("replicas").isPresent() ? " ×" + c.replicas() : "";
        line(out, "<text x=\"%s\" y=\"%s\" font-size=\"10\" fill=\"#45566b\">%s</text></g>",
                n(c.x() + 16), n(c.y() + 46), xml(shorten(c.type().replace('_', ' ').toLowerCase(Locale.ROOT)) + replicas));
    }

    private static void line(StringBuilder out, String format, Object... arguments) {
        out.append(arguments.length == 0 ? format : format.formatted(arguments)).append('\n');
    }

    private static String shorten(String text) {
        return text.length() <= MAX_NAME ? text : text.substring(0, MAX_NAME - 1) + "…";
    }

    private static String n(double value) {
        return String.format(Locale.ROOT, "%.1f", value).replace(".0", "");
    }

    static String xml(String text) {
        return text.replaceAll("[\\p{Cntrl}\\uFFFE\\uFFFF]", " ").replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
