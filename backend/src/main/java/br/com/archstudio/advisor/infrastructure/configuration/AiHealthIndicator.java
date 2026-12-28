package br.com.archstudio.advisor.infrastructure.configuration;

import br.com.archstudio.advisor.application.port.in.AdviseArchitecture;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/** Always UP: the assistant is optional. Its real availability is a detail. */
@Component("ai")
class AiHealthIndicator implements HealthIndicator {

    private final AdviseArchitecture advisor;

    AiHealthIndicator(AdviseArchitecture advisor) {
        this.advisor = advisor;
    }

    @Override
    public Health health() {
        return Health.up().withDetail("availability", advisor.status().availability()).build();
    }
}
