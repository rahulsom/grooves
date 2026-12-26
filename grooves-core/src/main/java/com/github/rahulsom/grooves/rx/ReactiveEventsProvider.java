package com.github.rahulsom.grooves.rx;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Flow;
import org.jspecify.annotations.Nullable;

/**
 * Provides events that are later than the last known snapshot up until the version specified.
 * If the version specified is null, then all events are returned.
 *
 * @param <AggregateT> the type of aggregate
 * @param <VersionOrTimestampT> the type of version or timestamp
 * @param <SnapshotT> the type of the last known snapshot
 * @param <EventT> the type of event returned
 */
@FunctionalInterface
public interface ReactiveEventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> {
    /**
     * Publishes all events in the range in replay order, including across aggregates.
     * The publisher must complete when the requested history has been emitted.
     *
     * @param aggregates the list of aggregates to get events for
     * @param versionOrTimestamp the maximum version or timestamp to include, or null for all events
     * @param lastSnapshot the last known snapshot to determine the starting point for events
     * @return a publisher of events that occurred after the last snapshot up to the specified version
     */
    Flow.Publisher<EventT> invoke(
            List<AggregateT> aggregates, @Nullable VersionOrTimestampT versionOrTimestamp, SnapshotT lastSnapshot);

    /**
     * Selects sequential merge replay when source histories are fetched per merge marker.
     *
     * @return whether reaching an inbound merge should restart replay with its source history
     */
    default boolean replayMergeHistory() {
        return false;
    }

    /**
     * Supplies additional history for an active inbound merge when its source events are loaded
     * separately. The returned history should end at the source's merge marker.
     *
     * @param merge the active inbound merge event
     * @return the source history, or an empty optional when it is already in the replay history
     */
    default Optional<Flow.Publisher<EventT>> beforeMerge(EventT merge) {
        return Optional.empty();
    }

    /**
     * Orders events after additional source history is loaded for a merge.
     *
     * @param events the combined history
     * @return the combined history in replay order
     */
    default List<EventT> orderMergedEvents(List<EventT> events) {
        return events;
    }

    /**
     * Checks whether the aggregate has any merge markers through the requested version, including
     * markers that were later reverted. Override this method to supply an indexed existence query that emits exactly one Boolean.
     * If the provider supplies no query, Grooves checks the event history.
     *
     * @param aggregate the aggregate to check
     * @param versionOrTimestamp the inclusive upper bound, or null to check all versions
     * @return a publisher of whether any merge markers exist, or an empty optional to use the history
     */
    default Optional<Flow.Publisher<Boolean>> hasMergeEvents(
            AggregateT aggregate, @Nullable VersionOrTimestampT versionOrTimestamp) {
        return Optional.empty();
    }
}
