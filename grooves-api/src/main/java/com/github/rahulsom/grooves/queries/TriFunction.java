package com.github.rahulsom.grooves.queries;

import org.jspecify.annotations.Nullable;

/**
 * A function that takes three arguments and produces a result.
 *
 * @param <T> the type of the first argument to the function
 * @param <U> the type of the second argument to the function
 * @param <V> the type of the third argument to the function
 * @param <R> the type of the result
 * @author Rahul Somasunderam
 */
@SuppressWarnings("WeakerAccess")
@FunctionalInterface
public interface TriFunction<
        T extends @Nullable Object,
        U extends @Nullable Object,
        V extends @Nullable Object,
        R extends @Nullable Object> {
    /**
     * Applies this function to the given arguments.
     *
     * @param t the first function argument
     * @param u the second function argument
     * @param v the third function argument
     * @return the function result
     */
    R apply(T t, U u, V v);
}
