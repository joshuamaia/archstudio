package br.com.archstudio.governance.domain.model;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.governance.domain.model.ReviewAlert.Classification;

import java.util.UUID;

/** A condition found to be true during an evaluation. */
public record Hit(UUID triggerId, ReviewTrigger.Type type, Severity severity, Classification classification,
                  String fingerprint, Evidence evidence) {
}
