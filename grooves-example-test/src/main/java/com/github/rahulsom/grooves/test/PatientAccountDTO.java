package com.github.rahulsom.grooves.test;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

/**
 * Patient account snapshot returned by the example API.
 *
 * @param balance the account balance
 * @param moneyMade the total money made
 * @param deprecatesIds identifiers of deprecated patients, when supplied directly
 * @param deprecates deprecated patients, when supplied as objects
 * @param aggregateId the patient identifier, when supplied directly
 * @param aggregate the patient, when supplied as an object
 * @param lastEventPosition the position of the last applied event
 * @param lastEventTimestamp the timestamp of the last applied event
 * @param name the patient's name
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PatientAccountDTO(
        BigDecimal balance,
        BigDecimal moneyMade,
        List<String> deprecatesIds,
        List<PatientDTO> deprecates,
        String aggregateId,
        PatientDTO aggregate,
        Long lastEventPosition,
        Object lastEventTimestamp,
        String name) {
    /**
     * Resolves the patient identifier from either representation.
     *
     * @return the identifier, or null if neither representation is present
     */
    public String getEffectiveAggregateId() {
        if (aggregateId != null) return aggregateId;
        if (aggregate != null) return aggregate.id();
        return null;
    }

    /**
     * Resolves deprecated patient identifiers from either representation.
     *
     * @return the identifiers, or an empty list if neither representation is present
     */
    public List<String> getEffectiveDeprecatesIds() {
        if (deprecatesIds != null) return deprecatesIds;
        if (deprecates != null) return deprecates.stream().map(PatientDTO::id).toList();
        return Collections.emptyList();
    }
}
