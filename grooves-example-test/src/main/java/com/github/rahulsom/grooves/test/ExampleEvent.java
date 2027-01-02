package com.github.rahulsom.grooves.test;

import java.util.Date;
import java.util.function.Supplier;

/**
 * Event fields populated by the example data fixtures.
 *
 * @param <AggregateT> the aggregate receiving the event
 */
public interface ExampleEvent<AggregateT> {
    /**
     * Initializes fixture metadata before persisting this event.
     *
     * @param aggregate the aggregate receiving the event
     * @param position supplies the next position for events without one
     * @param timestamp supplies the fixture timestamp
     */
    void initialize(AggregateT aggregate, Supplier<Long> position, Supplier<Date> timestamp);
}
