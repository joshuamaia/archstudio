package br.com.archstudio.governance.domain.model;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Facts behind an alert, copied so that they stay readable after the architecture changes.
 *
 * @param expected condition or previous value, as language-neutral text
 * @param observed value found
 * @param names    names of the elements at the time of the observation
 */
public record Evidence(String expected, String observed, List<UUID> componentIds, List<UUID> connectionIds,
                       Map<UUID, String> names, UUID simulationId, String simulationName, Integer referenceVersion) {

    boolean sameObservation(Evidence other) {
        return Objects.equals(observed, other.observed) && componentIds.equals(other.componentIds);
    }
}
