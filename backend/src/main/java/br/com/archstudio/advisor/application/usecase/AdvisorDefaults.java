package br.com.archstudio.advisor.application.usecase;

import br.com.archstudio.advisor.domain.model.AdvisorOptions;

/** Values that come from the administrative configuration. */
public record AdvisorDefaults(AdvisorOptions options, int maxConcurrentRequests) {
}
