package com.github.rahulsom.grooves.impl;

import com.github.rahulsom.grooves.GroovesQuery;
import com.github.rahulsom.grooves.GroovesResult;
import com.github.rahulsom.grooves.ReactiveGroovesQuery;
import com.github.rahulsom.grooves.functions.DeprecatedByProvider;
import com.github.rahulsom.grooves.functions.EventsProvider;
import com.github.rahulsom.grooves.functions.RevertedEventProvider;
import com.github.rahulsom.grooves.functions.SnapshotProvider;
import com.github.rahulsom.grooves.rx.ReactiveDeprecatedByProvider;
import com.github.rahulsom.grooves.rx.ReactiveEventsProvider;
import com.github.rahulsom.grooves.rx.ReactiveRevertedEventProvider;
import com.github.rahulsom.grooves.rx.ReactiveSnapshotProvider;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Flow;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Adapts asynchronous data loads to the shared snapshot replay engine.
 *
 * @param <AggregateT> the aggregate type
 * @param <VersionOrTimestampT> the version or timestamp type
 * @param <SnapshotT> the snapshot type
 * @param <EventT> the event type
 * @param <EventIdT> the event identifier type
 */
@RequiredArgsConstructor
public final class ReactiveGroovesQueryImpl<AggregateT, VersionOrTimestampT, SnapshotT, EventT, EventIdT>
        implements ReactiveGroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> {

    private final ReactiveSnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> snapshotProvider;
    private final ReactiveEventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> eventsProvider;
    private final ReactiveDeprecatedByProvider<EventT, AggregateT, EventIdT> deprecatedByProvider;
    private final ReactiveRevertedEventProvider<EventT> revertedEventProvider;
    private final ReplayFactory<AggregateT, VersionOrTimestampT, SnapshotT, EventT, EventIdT> replayFactory;

    @Override
    public Flow.Publisher<GroovesResult<SnapshotT, AggregateT, VersionOrTimestampT>> computeSnapshot(
            AggregateT aggregate, VersionOrTimestampT at, boolean redirect) {
        return QuerySubscription.publisher(loads -> replay(loads).computeSnapshot(aggregate, at, redirect));
    }

    @Override
    public Flow.Publisher<SnapshotT> computeSnapshot(AggregateT aggregate, VersionOrTimestampT at) {
        return QuerySubscription.publisher(loads -> replay(loads).computeSnapshot(aggregate, at));
    }

    private GroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> replay(PublisherLoad.Scope loads) {
        SnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> snapshots = new SnapshotProvider<>() {
            @Override
            public @Nullable SnapshotT invoke(AggregateT aggregate, VersionOrTimestampT at) {
                return loads.optional(() -> snapshotProvider.invoke(aggregate, at))
                        .orElse(null);
            }

            @Override
            public boolean hasMergeFreePrefix(SnapshotT snapshot) {
                return snapshotProvider.hasMergeFreePrefix(snapshot);
            }
        };

        EventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> events = new EventsProvider<>() {
            @Override
            public Stream<EventT> invoke(
                    List<AggregateT> aggregates, @Nullable VersionOrTimestampT at, SnapshotT lastSnapshot) {
                return loads.all(() -> eventsProvider.invoke(aggregates, at, lastSnapshot)).stream();
            }

            @Override
            public Optional<Boolean> hasMergeEvents(AggregateT aggregate, @Nullable VersionOrTimestampT at) {
                return eventsProvider.hasMergeEvents(aggregate, at).map(publisher -> loads.one(() -> publisher));
            }
        };

        return replayFactory.create(
                snapshots,
                events,
                event -> loads.one(() -> deprecatedByProvider.invoke(event)),
                event -> loads.optional(() -> revertedEventProvider.invoke(event))
                        .orElse(null));
    }

    /**
     * Creates a replay query with the data adapters for a single subscription.
     *
     * @param <AggregateT> the aggregate type
     * @param <VersionOrTimestampT> the version or timestamp type
     * @param <SnapshotT> the snapshot type
     * @param <EventT> the event type
     * @param <EventIdT> the event identifier type
     */
    @FunctionalInterface
    public interface ReplayFactory<AggregateT, VersionOrTimestampT, SnapshotT, EventT, EventIdT> {
        /**
         * Combines the configured replay callbacks with the subscription's data adapters.
         *
         * @param snapshots the adapted snapshot lookup
         * @param events the adapted event history lookup
         * @param deprecatedBy the adapted merge counterpart lookup
         * @param revertedEvents the adapted reverted event lookup
         * @return a query using the adapted lookups
         */
        GroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> create(
                SnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> snapshots,
                EventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> events,
                DeprecatedByProvider<EventT, AggregateT, EventIdT> deprecatedBy,
                RevertedEventProvider<EventT> revertedEvents);
    }
}
