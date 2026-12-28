package br.com.archstudio.exchange.application.port.out;

import br.com.archstudio.exchange.domain.model.ArchitectureDocument;

public interface DocumentParser {

    /** Rejects anything that does not satisfy the published schema. */
    ArchitectureDocument parse(String json);
}
