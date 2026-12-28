package br.com.archstudio.advisor.domain.model;

import java.util.Map;

/** Compact description sent to the model. {@code references} maps the codes used in the text (C1, C2...) to names. */
public record AdvisorContext(String text, Map<String, String> references, boolean truncated) {
}
