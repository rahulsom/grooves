package com.github.rahulsom.grooves.queries.internal;

/**
 * Immutable class that can store two objects.
 *
 * @param <FirstT>  Type of first object
 * @param <SecondT> Type of second object
 * @author Rahul Somasunderam
 */
public record Pair<FirstT, SecondT>(FirstT first, SecondT second) {}
