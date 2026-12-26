package com.github.rahulsom.grooves.test;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Patient health snapshot returned by the example API.
 *
 * @param aggregateId the patient identifier, when supplied directly
 * @param aggregate the patient, when supplied as an object
 * @param name the patient's name, if present in the snapshot
 * @param lastEventPosition the position of the last applied event
 * @param procedures the patient's procedures
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PatientHealthDTO(
        @Nullable String aggregateId,
        @Nullable PatientDTO aggregate,
        @Nullable String name,
        Long lastEventPosition,
        List<ProcedureDTO> procedures) {
    /**
     * Resolves the patient identifier from either representation.
     *
     * @return the identifier, or null if neither representation is present
     */
    public @Nullable String getEffectiveAggregateId() {
        if (aggregateId != null) return aggregateId;
        if (aggregate != null) return aggregate.id();
        return null;
    }
}
