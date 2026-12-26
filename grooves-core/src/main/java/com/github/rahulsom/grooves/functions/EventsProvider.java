package com.github.rahulsom.grooves.functions;

import com.github.rahulsom.grooves.logging.Trace;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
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
public interface EventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> {
    /**
     * Provides a stream of events for the aggregates within the version/timestamp range.
     *
     * @param aggregates the list of aggregates to get events for
     * @param versionOrTimestamp the maximum version or timestamp to include, or null for all events
     * @param lastSnapshot the last known snapshot to determine the starting point for events
     * @return a stream of events that occurred after the last snapshot up to the specified version
     */
    @Trace
    Stream<EventT> invoke(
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
     * @return the source history, or an empty stream when it is already in the replay history
     */
    default Stream<EventT> beforeMerge(EventT merge) {
        return Stream.empty();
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
     * markers that were later reverted. Override this method to use an indexed existence query.
     * If the provider supplies no answer, Grooves checks the event stream.
     *
     * @param aggregate the aggregate to check
     * @param versionOrTimestamp the inclusive upper bound, or null to check all versions
     * @return whether the aggregate has a Deprecates or DeprecatedBy event in the requested history,
     *     or empty if the provider does not perform this lookup
     */
    default Optional<Boolean> hasMergeEvents(AggregateT aggregate, @Nullable VersionOrTimestampT versionOrTimestamp) {
        return Optional.empty();
    }
}
