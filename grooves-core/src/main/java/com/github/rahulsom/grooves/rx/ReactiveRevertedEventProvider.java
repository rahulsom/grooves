package com.github.rahulsom.grooves.rx;

import java.util.concurrent.Flow;

/**
 * Given a revert event, provides the event that is reverted by it.
 *
 * @param <EventT> the type of event
 */
@FunctionalInterface
public interface ReactiveRevertedEventProvider<EventT> {
    /**
     * Given a revert event, returns the original event that is being reverted.
     *
     * @param event the revert event
     * @return a publisher emitting the original event, or completing empty if it cannot be found
     */
    Flow.Publisher<EventT> invoke(EventT event);
}
