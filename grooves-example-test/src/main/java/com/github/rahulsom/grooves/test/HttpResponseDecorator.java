package com.github.rahulsom.grooves.test;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Optional;
import okhttp3.Response;
import org.jspecify.annotations.Nullable;

/**
 * Decorates a Response from OkHttp with some useful methods.
 *
 * @param <T> the type of the deserialized response body
 * @param response the HTTP response
 * @param typeReference the type used to deserialize the response body
 */
public record HttpResponseDecorator<T>(Response response, TypeReference<T> typeReference) {

    /**
     * Creates a decorator with a default type reference.
     *
     * @param response the HTTP response
     */
    public HttpResponseDecorator(Response response) {
        this(response, new TypeReference<>() {});
    }

    /**
     * Returns the deserialized response body.
     *
     * @return the parsed JSON, or null if no body was returned
     */
    public @Nullable T getData() {
        return Optional.ofNullable(response.body())
                .map(it -> {
                    try {
                        return it.string();
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                })
                .map(it -> {
                    try {
                        return new ObjectMapper().readValue(it, typeReference);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                })
                .orElse(null);
    }

    /**
     * Returns the status code of the response.
     *
     * @return the status code
     */
    public int getStatus() {
        return response.code();
    }
}
