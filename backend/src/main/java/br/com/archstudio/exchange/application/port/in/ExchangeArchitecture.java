package br.com.archstudio.exchange.application.port.in;

import br.com.archstudio.exchange.domain.model.ArchitectureDocument;

import java.util.UUID;

public interface ExchangeArchitecture {

    enum TextFormat { MERMAID, PLANTUML, SVG, MARKDOWN }

    ArchitectureDocument export(UUID projectId, UUID versionId);

    String export(UUID projectId, UUID versionId, TextFormat format);

    /** Validates the raw JSON against the schema and creates a project. Returns its identifier. */
    UUID importJson(String json);
}
