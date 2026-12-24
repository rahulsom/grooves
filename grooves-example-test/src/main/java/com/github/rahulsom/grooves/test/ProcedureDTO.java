package com.github.rahulsom.grooves.test;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Procedure data returned by the example API.
 *
 * @param code the procedure code
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProcedureDTO(String code) {}
