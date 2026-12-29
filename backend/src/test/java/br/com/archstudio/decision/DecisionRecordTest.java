package br.com.archstudio.decision;

import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionRecord.Content;
import br.com.archstudio.decision.domain.model.DecisionRecord.Edition;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.shared.domain.exception.DomainException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DecisionRecordTest {

    private static Content content(String decision) {
        return new Content("c", "p", "", null, decision, "", null, null, null);
    }

    private static DecisionRecord proposal(boolean ai) {
        return DecisionRecord.propose(UUID.randomUUID(), 1,
                new Edition(" Use Kafka ", DecisionStatus.PROPOSED, content(""), null, null, null, null), ai, Instant.EPOCH);
    }

    private static DecisionRecord change(DecisionRecord d, DecisionStatus status, String decision) {
        return d.edit(new Edition(d.title(), status, content(decision), List.of(), List.of(), null, null), 0, Instant.EPOCH);
    }

    @Test
    void suggestionsFromTheAssistantStartAsProposals() {
        assertThat(proposal(true).status()).isEqualTo(DecisionStatus.PROPOSED);
        assertThat(proposal(true).title()).isEqualTo("Use Kafka");
    }

    @Test
    void acceptanceRequiresADecision() {
        assertThatThrownBy(() -> change(proposal(false), DecisionStatus.ACCEPTED, "  ")).isInstanceOf(DomainException.class);
        assertThat(change(proposal(false), DecisionStatus.ACCEPTED, "Yes").status()).isEqualTo(DecisionStatus.ACCEPTED);
    }

    @Test
    void acceptedDecisionsCannotReturnToProposal() {
        var accepted = change(proposal(false), DecisionStatus.ACCEPTED, "Yes");
        assertThatThrownBy(() -> change(accepted, DecisionStatus.PROPOSED, "Yes")).isInstanceOf(DomainException.class);
        var superseded = change(accepted, DecisionStatus.SUPERSEDED, "Yes");
        assertThatThrownBy(() -> change(superseded, DecisionStatus.ACCEPTED, "Yes")).isInstanceOf(DomainException.class);
        assertThat(DecisionStatus.DEPRECATED.next()).contains(DecisionStatus.SUPERSEDED);
        assertThat(DecisionStatus.REJECTED.next()).contains(DecisionStatus.PROPOSED);
    }

    @Test
    void cannotRelateToItself() {
        var d = proposal(false);
        assertThatThrownBy(() -> d.edit(new Edition("t", DecisionStatus.PROPOSED, d.content(), null, List.of(d.id()), null, null), 0, Instant.EPOCH))
                .isInstanceOf(DomainException.class);
    }
}
