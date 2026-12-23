package com.github.rahulsom.grooves.test;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Patient data returned by the example API.
 *
 * @param id the patient's identifier
 * @param uniqueId the patient's unique identifier
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PatientDTO(String id, String uniqueId) {}
