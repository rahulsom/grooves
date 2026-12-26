package com.github.rahulsom.grooves.rx;

import com.github.rahulsom.grooves.DeprecatedByResult;
import java.util.concurrent.Flow;

/**
 * Identifies the Aggregate that is deprecated by the given event, and the event id that's the
 * converse of the given event.
 *
 * @param <EventT> the type of event
 * @param <AggregateT> the type of aggregate
 * @param <EventIdT> the type of event identifier
 */
@FunctionalInterface
public interface ReactiveDeprecatedByProvider<EventT, AggregateT, EventIdT> {
    /**
     * Determines which aggregate is deprecated by the given event and provides the event ID.
     *
     * @param event the event that potentially deprecates another aggregate
     * @return a publisher emitting exactly one result with the other aggregate and converse event ID
     */
    Flow.Publisher<DeprecatedByResult<AggregateT, EventIdT>> invoke(EventT event);
}
