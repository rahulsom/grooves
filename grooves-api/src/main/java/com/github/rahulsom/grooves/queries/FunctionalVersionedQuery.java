package com.github.rahulsom.grooves.queries;

import com.github.rahulsom.grooves.api.EventApplyOutcome;
import com.github.rahulsom.grooves.api.events.BaseEvent;
import com.github.rahulsom.grooves.api.snapshots.VersionedSnapshot;
import com.github.rahulsom.grooves.queries.internal.SimpleExecutor;
import com.github.rahulsom.grooves.queries.internal.SimpleQuery;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.Generated;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

/**
 * Util class to build Versioned Queries in a Functional Style.
 *
 * @param <AggregateT>   The aggregate over which the query executes
 * @param <EventIdT>     The type of the EventT's id field
 * @param <EventT>       The type of the Event
 * @param <SnapshotIdT>  The type of the SnapshotT's id field
 * @param <SnapshotT>    The type of the Snapshot
 *
 * @author Rahul Somasunderam
 */
@Builder(builderMethodName = "newBuilder", setterPrefix = "with")
public class FunctionalVersionedQuery<
                AggregateT,
                EventIdT,
                EventT extends BaseEvent<AggregateT, EventIdT, EventT>,
                SnapshotIdT,
                SnapshotT extends VersionedSnapshot<AggregateT, SnapshotIdT, EventIdT, EventT>>
        implements VersionedQuerySupport<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT>,
                SimpleQuery<AggregateT, EventIdT, EventT, EventT, SnapshotIdT, SnapshotT> {

    private final @Nullable BiFunction<Long, AggregateT, Publisher<SnapshotT>> snapshot;
    private final @Nullable Supplier<SnapshotT> emptySnapshot;
    private final @Nullable TriFunction<AggregateT, @Nullable SnapshotT, Long, Publisher<EventT>> events;
    private final @Nullable Predicate<SnapshotT> applyEvents;
    private final @Nullable BiConsumer<SnapshotT, AggregateT> deprecator;
    private final @Nullable TriFunction<Exception, SnapshotT, EventT, Publisher<EventApplyOutcome>> exceptionHandler;
    private final @Nullable BiFunction<EventT, SnapshotT, Publisher<EventApplyOutcome>> eventHandler;

    @Override
    public SimpleExecutor<AggregateT, EventIdT, EventT, ?, SnapshotIdT, SnapshotT, ?> getExecutor() {
        return new SimpleExecutor<>();
    }

    @Override
    public Publisher<SnapshotT> getSnapshot(long version, AggregateT aggregate) {
        return Objects.requireNonNull(snapshot).apply(version, aggregate);
    }

    @Override
    public SnapshotT createEmptySnapshot() {
        return Objects.requireNonNull(emptySnapshot).get();
    }

    @Override
    public Publisher<EventT> getUncomputedEvents(AggregateT aggregate, @Nullable SnapshotT lastSnapshot, long version) {
        Objects.requireNonNull(events);
        return events.apply(aggregate, lastSnapshot, version);
    }

    @Override
    public boolean shouldEventsBeApplied(SnapshotT snapshot) {
        return Objects.requireNonNull(applyEvents).test(snapshot);
    }

    @Override
    public void addToDeprecates(SnapshotT snapshot, AggregateT deprecatedAggregate) {
        Objects.requireNonNull(deprecator).accept(snapshot, deprecatedAggregate);
    }

    @Override
    public Publisher<EventApplyOutcome> onException(Exception e, SnapshotT snapshot, EventT event) {
        return Objects.requireNonNull(exceptionHandler).apply(e, snapshot, event);
    }

    @Override
    public Publisher<EventApplyOutcome> applyEvent(EventT event, SnapshotT snapshot) {
        return Objects.requireNonNull(eventHandler).apply(event, snapshot);
    }

    /**
     * Builder for FunctionalVersionedQuery.
     *
     * @param <AggregateT>   The aggregate over which the query executes
     * @param <EventIdT>     The type of the EventT's id field
     * @param <EventT>       The type of the Event
     * @param <SnapshotIdT>  The type of the SnapshotT's id field
     * @param <SnapshotT>    The type of the Snapshot
     */
    @Generated
    public static class FunctionalVersionedQueryBuilder<
            AggregateT,
            EventIdT,
            EventT extends BaseEvent<AggregateT, EventIdT, EventT>,
            SnapshotIdT,
            SnapshotT extends VersionedSnapshot<AggregateT, SnapshotIdT, EventIdT, EventT>> {}
}
