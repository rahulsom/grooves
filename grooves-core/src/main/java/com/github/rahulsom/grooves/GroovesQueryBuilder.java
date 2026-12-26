package com.github.rahulsom.grooves;

import com.github.rahulsom.grooves.functions.ApplyMoreEventsPredicate;
import com.github.rahulsom.grooves.functions.DeprecatedByProvider;
import com.github.rahulsom.grooves.functions.Deprecator;
import com.github.rahulsom.grooves.functions.EmptySnapshotProvider;
import com.github.rahulsom.grooves.functions.EventClassifier;
import com.github.rahulsom.grooves.functions.EventHandler;
import com.github.rahulsom.grooves.functions.EventIdProvider;
import com.github.rahulsom.grooves.functions.EventVersioner;
import com.github.rahulsom.grooves.functions.EventsProvider;
import com.github.rahulsom.grooves.functions.ExceptionHandler;
import com.github.rahulsom.grooves.functions.RevertedEventProvider;
import com.github.rahulsom.grooves.functions.SnapshotProvider;
import com.github.rahulsom.grooves.functions.SnapshotVersioner;
import com.github.rahulsom.grooves.impl.GroovesQueryImpl;
import com.github.rahulsom.grooves.impl.ReactiveGroovesQueryImpl;
import com.github.rahulsom.grooves.rx.ReactiveDeprecatedByProvider;
import com.github.rahulsom.grooves.rx.ReactiveEventsProvider;
import com.github.rahulsom.grooves.rx.ReactiveRevertedEventProvider;
import com.github.rahulsom.grooves.rx.ReactiveSnapshotProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Flow;
import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Configures snapshot replay for a {@link GroovesQuery} or a {@link ReactiveGroovesQuery}.
 *
 * @param <AggregateT>          The type of the Aggregate
 * @param <VersionOrTimestampT> The type of the fields that denotes version or timestamp
 * @param <SnapshotT>           The type of the Snapshot being computed
 * @param <EventT>              The type of the Event
 * @param <EventIdT>            The type of the Event identifier
 */
@Builder
public class GroovesQueryBuilder<AggregateT, VersionOrTimestampT, SnapshotT, EventT, EventIdT> {

    private final @Nullable SnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> snapshotProvider;
    private final @Nullable EmptySnapshotProvider<AggregateT, SnapshotT> emptySnapshotProvider;
    private final @Nullable EventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> eventsProvider;
    private final @Nullable ApplyMoreEventsPredicate<SnapshotT> applyMoreEventsPredicate;
    private final @Nullable Deprecator<SnapshotT, EventT> deprecator;
    private final @Nullable ExceptionHandler<SnapshotT, EventT> exceptionHandler;
    private final @Nullable EventHandler<EventT, SnapshotT> eventHandler;
    private final @Nullable EventClassifier<EventT> eventClassifier;
    private final @Nullable EventVersioner<EventT, VersionOrTimestampT> eventVersionProvider;
    private final @Nullable SnapshotVersioner<SnapshotT, VersionOrTimestampT> snapshotVersionSetter;
    private final @Nullable DeprecatedByProvider<EventT, AggregateT, EventIdT> deprecatedByProvider;
    private final @Nullable RevertedEventProvider<EventT> revertedEventProvider;
    private final @Nullable EventIdProvider<EventT, EventIdT> eventIdProvider;

    /**
     * Creates a query using the blocking data providers.
     *
     * @return the configured query
     */
    public GroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> toQuery() {
        validate(
                snapshotProvider,
                eventsProvider,
                deprecatedByProvider,
                revertedEventProvider,
                emptySnapshotProvider,
                eventHandler);
        return createQuery(
                Objects.requireNonNull(snapshotProvider),
                Objects.requireNonNull(eventsProvider),
                Objects.requireNonNull(deprecatedByProvider),
                Objects.requireNonNull(revertedEventProvider),
                Objects.requireNonNull(emptySnapshotProvider),
                Objects.requireNonNull(eventHandler));
    }

    /**
     * Creates a reactive query using the same snapshot and event processing callbacks.
     * Only the four reactive data providers are needed for this variant.
     *
     * @param snapshots the reactive snapshot lookup
     * @param events the reactive event history lookup
     * @param deprecatedBy the reactive merge counterpart lookup
     * @param revertedEvents the reactive reverted event lookup
     * @return the configured reactive query
     */
    public ReactiveGroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> toReactiveQuery(
            ReactiveSnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> snapshots,
            ReactiveEventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> events,
            ReactiveDeprecatedByProvider<EventT, AggregateT, EventIdT> deprecatedBy,
            ReactiveRevertedEventProvider<EventT> revertedEvents) {
        validate(snapshots, events, deprecatedBy, revertedEvents, emptySnapshotProvider, eventHandler);
        return new ReactiveGroovesQueryImpl<>(
                snapshots, events, deprecatedBy, revertedEvents, null, null, this::createReactiveReplay);
    }

    /**
     * Creates a reactive query with publisher-based empty snapshot creation and event application.
     * The empty snapshot and event handler publishers must each emit one value and complete.
     *
     * @param snapshots the reactive snapshot lookup
     * @param events the reactive event history lookup
     * @param deprecatedBy the reactive merge counterpart lookup
     * @param revertedEvents the reactive reverted event lookup
     * @param emptySnapshots the reactive empty snapshot provider
     * @param applyEvent the reactive event handler
     * @return the configured reactive query
     */
    public ReactiveGroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> toReactiveQuery(
            ReactiveSnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> snapshots,
            ReactiveEventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> events,
            ReactiveDeprecatedByProvider<EventT, AggregateT, EventIdT> deprecatedBy,
            ReactiveRevertedEventProvider<EventT> revertedEvents,
            Function<AggregateT, Flow.Publisher<SnapshotT>> emptySnapshots,
            BiFunction<EventT, SnapshotT, Flow.Publisher<EventApplyOutcome>> applyEvent) {
        validate(snapshots, events, deprecatedBy, revertedEvents, emptySnapshots, applyEvent);
        return new ReactiveGroovesQueryImpl<>(
                snapshots,
                events,
                deprecatedBy,
                revertedEvents,
                emptySnapshots,
                applyEvent,
                this::createReactiveReplay);
    }

    private void validate(
            @Nullable Object snapshots,
            @Nullable Object events,
            @Nullable Object deprecatedBy,
            @Nullable Object revertedEvents,
            @Nullable Object emptySnapshots,
            @Nullable Object applyEvent) {
        ArrayList<String> exceptions = new ArrayList<>();
        checkNotNull(exceptions, snapshots, "snapshotProvider is not set");
        checkNotNull(exceptions, emptySnapshots, "emptySnapshotProvider is not set");
        checkNotNull(exceptions, events, "eventsProvider is not set");
        checkNotNull(exceptions, exceptionHandler, "exceptionHandler is not set");
        checkNotNull(exceptions, applyEvent, "eventHandler is not set");
        checkNotNull(exceptions, eventClassifier, "eventClassifier is not set");
        checkNotNull(exceptions, applyMoreEventsPredicate, "applyMoreEventsPredicate is not set");
        checkNotNull(exceptions, deprecator, "deprecator is not set");
        checkNotNull(exceptions, eventVersionProvider, "eventVersionProvider is not set");
        checkNotNull(exceptions, snapshotVersionSetter, "snapshotVersionSetter is not set");
        checkNotNull(exceptions, deprecatedBy, "deprecatedByProvider is not set");
        checkNotNull(exceptions, revertedEvents, "revertedEventProvider is not set");
        checkNotNull(exceptions, eventIdProvider, "eventIdProvider is not set");

        if (!exceptions.isEmpty()) {
            var failure = new IllegalStateException(exceptions.removeFirst());
            exceptions.stream().map(IllegalStateException::new).forEach(failure::addSuppressed);
            throw failure;
        }
    }

    private GroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> createReactiveReplay(
            SnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> snapshots,
            EventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> events,
            DeprecatedByProvider<EventT, AggregateT, EventIdT> deprecatedBy,
            RevertedEventProvider<EventT> revertedEvents,
            @Nullable EmptySnapshotProvider<AggregateT, SnapshotT> emptySnapshots,
            @Nullable EventHandler<EventT, SnapshotT> applyEvent) {
        return createQuery(
                snapshots,
                events,
                deprecatedBy,
                revertedEvents,
                emptySnapshots != null ? emptySnapshots : Objects.requireNonNull(emptySnapshotProvider),
                applyEvent != null ? applyEvent : Objects.requireNonNull(eventHandler));
    }

    private GroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> createQuery(
            SnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> snapshots,
            EventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> events,
            DeprecatedByProvider<EventT, AggregateT, EventIdT> deprecatedBy,
            RevertedEventProvider<EventT> revertedEvents,
            EmptySnapshotProvider<AggregateT, SnapshotT> emptySnapshots,
            EventHandler<EventT, SnapshotT> applyEvent) {
        return new GroovesQueryImpl<>(
                snapshots,
                emptySnapshots,
                events,
                Objects.requireNonNull(applyMoreEventsPredicate),
                Objects.requireNonNull(eventClassifier),
                Objects.requireNonNull(deprecator),
                Objects.requireNonNull(exceptionHandler),
                applyEvent,
                Objects.requireNonNull(eventVersionProvider),
                Objects.requireNonNull(snapshotVersionSetter),
                deprecatedBy,
                revertedEvents,
                Objects.requireNonNull(eventIdProvider));
    }

    private void checkNotNull(List<String> exceptions, @Nullable Object function, String message) {
        if (function == null) {
            exceptions.add(message);
        }
    }
}
