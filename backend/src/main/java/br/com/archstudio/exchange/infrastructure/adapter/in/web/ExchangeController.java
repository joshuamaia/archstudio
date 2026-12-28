package br.com.archstudio.exchange.infrastructure.adapter.in.web;

import br.com.archstudio.exchange.application.port.in.ExchangeArchitecture;
import br.com.archstudio.exchange.application.port.in.ExchangeArchitecture.TextFormat;
import br.com.archstudio.shared.domain.exception.DomainException;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Architecture as code")
class ExchangeController {

    record ImportResponse(UUID projectId) {
    }

    private final ExchangeArchitecture exchange;

    ExchangeController(ExchangeArchitecture exchange) {
        this.exchange = exchange;
    }

    /** Formats: json, mermaid, plantuml, svg and markdown. PNG is produced in the browser from the SVG. */
    @GetMapping("/projects/{projectId}/export")
    ResponseEntity<Object> export(@PathVariable UUID projectId, @RequestParam(defaultValue = "json") String format,
                                  @RequestParam(required = false) UUID versionId) {
        return switch (format.toLowerCase()) {
            case "json" -> ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(exchange.export(projectId, versionId));
            case "mermaid" -> text(projectId, versionId, TextFormat.MERMAID, "text/plain");
            case "plantuml" -> text(projectId, versionId, TextFormat.PLANTUML, "text/plain");
            case "markdown" -> text(projectId, versionId, TextFormat.MARKDOWN, "text/markdown");
            case "svg" -> text(projectId, versionId, TextFormat.SVG, "image/svg+xml");
            default -> throw DomainException.invalid("unknown-format", "Unknown export format");
        };
    }

    private ResponseEntity<Object> text(UUID projectId, UUID versionId, TextFormat format, String type) {
        return ResponseEntity.ok().header("Content-Type", type + ";charset=UTF-8")
                // An SVG opened directly must not be able to run anything.
                .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'")
                .body(exchange.export(projectId, versionId, format));
    }

    @PostMapping(value = "/projects/import", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ImportResponse importProject(@RequestBody String document) {
        return new ImportResponse(exchange.importJson(document));
    }

    @GetMapping(value = "/schemas/architecture-1.0", produces = MediaType.APPLICATION_JSON_VALUE)
    Resource schema() {
        return new ClassPathResource("schema/architecture-1.0.schema.json");
    }
}
