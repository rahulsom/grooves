package com.github.rahulsom.grooves.functions;

import com.github.rahulsom.grooves.logging.Trace;
import org.jspecify.annotations.Nullable;

/**
 * Given a revert event, provides the event that is reverted by it.
 *
 * @param <EventT> the type of event
 */
@FunctionalInterface
public interface RevertedEventProvider<EventT> {
    /**
     * Given a revert event, returns the original event that is being reverted.
     *
     * @param event the revert event
     * @return the original event that is reverted by the given revert event, or null if it cannot be found
     */
    @Trace
    @Nullable
    EventT invoke(EventT event);
}
