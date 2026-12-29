package br.com.archstudio.decision;

import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.decision.domain.model.ReviewTrigger.Operator;
import br.com.archstudio.decision.domain.model.ReviewTrigger.Type;
import br.com.archstudio.shared.domain.exception.DomainException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReviewTriggerTest {

    private static ReviewTrigger trigger(Type type, String subject, Operator operator, String value) {
        return new ReviewTrigger(null, type, type == Type.SIMULATION ? UUID.randomUUID() : null, subject, null, operator, value, null, false, null);
    }

    /** An incomplete condition is refused with an explanation, whoever wrote it: a person, a client or a model. */
    @ParameterizedTest
    @EnumSource(value = Type.class, names = {"INSTANCES", "COUPLING", "PROPERTY", "INDICATOR", "REVIEW_DATE", "ASSUMPTION_EXPIRED"})
    void refusesIncompleteConditions(Type type) {
        assertThatThrownBy(() -> trigger(type, null, null, null)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> trigger(type, null, Operator.GT, type == Type.INSTANCES || type == Type.COUPLING ? "many" : "1"))
                .isInstanceOf(DomainException.class);
    }

    @ParameterizedTest
    @CsvSource({"GT,1,2,true", "GT,1,1,false", "GTE,1,1,true", "LT,60,59.5,true", "LTE,60,60.1,false", "EQ,cloud,Cloud,true",
            "NEQ,cloud,on-premises,true", "NEQ,3,3.0,false"})
    void comparesNumbersAsNumbersAndTextsIgnoringCase(Operator operator, String reference, String observed, boolean expected) {
        assertThat(trigger(Type.PROPERTY, "x", operator, reference).matches(observed)).isEqualTo(expected);
    }

    @Test
    void aValueThatWasNotInformedNeverMatches() {
        assertThat(trigger(Type.PROPERTY, "x", Operator.NEQ, "cloud").matches(null)).isFalse();
    }
}
