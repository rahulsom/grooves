package com.github.rahulsom.grooves;

import com.github.rahulsom.grooves.QueryBuilderSupport.Callback;
import com.github.rahulsom.grooves.QueryBuilderSupport.ReplayCallbacks;
import com.github.rahulsom.grooves.QueryBuilderSupport.Validation;
import com.github.rahulsom.grooves.functions.ApplyMoreEventsPredicate;
import com.github.rahulsom.grooves.functions.Deprecator;
import com.github.rahulsom.grooves.functions.EmptySnapshotProvider;
import com.github.rahulsom.grooves.functions.EventClassifier;
import com.github.rahulsom.grooves.functions.EventHandler;
import com.github.rahulsom.grooves.functions.EventIdProvider;
import com.github.rahulsom.grooves.functions.EventVersioner;
import com.github.rahulsom.grooves.functions.ExceptionHandler;
import com.github.rahulsom.grooves.functions.SnapshotVersioner;
import com.github.rahulsom.grooves.impl.ReactiveGroovesQueryImpl;
import com.github.rahulsom.grooves.rx.ReactiveDeprecatedByProvider;
import com.github.rahulsom.grooves.rx.ReactiveEventsProvider;
import com.github.rahulsom.grooves.rx.ReactiveRevertedEventProvider;
import com.github.rahulsom.grooves.rx.ReactiveSnapshotProvider;
import java.util.Objects;
import java.util.concurrent.Flow;
import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Configures snapshot replay for a {@link ReactiveGroovesQuery}.
 *
 * @param <AggregateT>          The type of the Aggregate
 * @param <VersionOrTimestampT> The type of the fields that denotes version or timestamp
 * @param <SnapshotT>           The type of the Snapshot being computed
 * @param <EventT>              The type of the Event
 * @param <EventIdT>            The type of the Event identifier
 */
@Builder
public class ReactiveGroovesQueryBuilder<AggregateT, VersionOrTimestampT, SnapshotT, EventT, EventIdT> {

    private final @Nullable ReactiveSnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> snapshotProvider;
    private final @Nullable ReactiveEventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> eventsProvider;
    private final @Nullable ReactiveDeprecatedByProvider<EventT, AggregateT, EventIdT> deprecatedByProvider;
    private final @Nullable ReactiveRevertedEventProvider<EventT> revertedEventProvider;
    private final @Nullable Function<AggregateT, Flow.Publisher<SnapshotT>> emptySnapshotProvider;
    private final @Nullable BiFunction<EventT, SnapshotT, Flow.Publisher<EventApplyOutcome>> eventHandler;
    private final @Nullable EmptySnapshotProvider<AggregateT, SnapshotT> blockingEmptySnapshotProvider;
    private final @Nullable EventHandler<EventT, SnapshotT> blockingEventHandler;
    private final @Nullable ApplyMoreEventsPredicate<SnapshotT> applyMoreEventsPredicate;
    private final @Nullable Deprecator<SnapshotT, EventT> deprecator;
    private final @Nullable ExceptionHandler<SnapshotT, EventT> exceptionHandler;
    private final @Nullable EventClassifier<EventT> eventClassifier;
    private final @Nullable EventVersioner<EventT, VersionOrTimestampT> eventVersionProvider;
    private final @Nullable SnapshotVersioner<SnapshotT, VersionOrTimestampT> snapshotVersionSetter;
    private final @Nullable EventIdProvider<EventT, EventIdT> eventIdProvider;

    /**
     * Creates a query using the reactive data providers configured on the builder.
     * Empty snapshot and event handler publishers must emit one value and complete.
     * Use the blocking callback setters to provide synchronous implementations for
     * either operation. A configured publisher callback takes precedence.
     *
     * @return the configured query
     */
    public ReactiveGroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> toQuery() {
        var callbacks = replayCallbacks();
        var validation = new Validation();
        validateProviders(validation);
        callbacks.validate(validation);
        validation.throwIfInvalid();
        return new ReactiveGroovesQueryImpl<>(
                Objects.requireNonNull(snapshotProvider),
                Objects.requireNonNull(eventsProvider),
                Objects.requireNonNull(deprecatedByProvider),
                Objects.requireNonNull(revertedEventProvider),
                emptySnapshotProvider,
                eventHandler,
                (snapshots, events, deprecatedBy, revertedEvents, emptySnapshots, applyEvent) -> callbacks.createQuery(
                        snapshots,
                        events,
                        deprecatedBy,
                        revertedEvents,
                        emptySnapshots != null ? emptySnapshots : Objects.requireNonNull(blockingEmptySnapshotProvider),
                        applyEvent != null ? applyEvent : Objects.requireNonNull(blockingEventHandler)));
    }

    private void validateProviders(Validation validation) {
        validation.require(Callback.SNAPSHOT_PROVIDER, snapshotProvider);
        validation.require(Callback.EVENTS_PROVIDER, eventsProvider);
        validation.require(Callback.DEPRECATED_BY_PROVIDER, deprecatedByProvider);
        validation.require(Callback.REVERTED_EVENT_PROVIDER, revertedEventProvider);
        validation.requireEither(
                Callback.EMPTY_SNAPSHOT_PROVIDER,
                emptySnapshotProvider,
                blockingEmptySnapshotProvider,
                "blockingEmptySnapshotProvider");
        validation.requireEither(Callback.EVENT_HANDLER, eventHandler, blockingEventHandler, "blockingEventHandler");
    }

    private ReplayCallbacks<VersionOrTimestampT, SnapshotT, EventT, EventIdT> replayCallbacks() {
        return new ReplayCallbacks<>(
                applyMoreEventsPredicate,
                eventClassifier,
                deprecator,
                exceptionHandler,
                eventVersionProvider,
                snapshotVersionSetter,
                eventIdProvider);
    }
}
