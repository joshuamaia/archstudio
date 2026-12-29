package br.com.archstudio.advisor.domain.model;

import java.util.Map;
import java.util.UUID;

/** Compact description sent to the model. {@code references} maps the codes used in the text (C1, C2...) to names and {@code ids} to the components. */
public record AdvisorContext(String text, Map<String, String> references, Map<String, UUID> ids, boolean truncated) {
}
