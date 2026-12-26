package com.github.rahulsom.grooves.test;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A request to the REST API.
 *
 * @param path the path to the resource
 * @param query the query parameters
 */
public record RestRequest(String path, @Nullable Map<String, Object> query) {
    /**
     * Creates a new RestRequest.
     *
     * @param path The path to the resource
     */
    public RestRequest(String path) {
        this(path, Map.of());
    }
}
