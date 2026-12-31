package com.github.rahulsom.grooves;

import com.github.rahulsom.grooves.QueryBuilderSupport.Callback;
import com.github.rahulsom.grooves.QueryBuilderSupport.ReplayCallbacks;
import com.github.rahulsom.grooves.QueryBuilderSupport.Validation;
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
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Configures snapshot replay for a {@link GroovesQuery}.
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
        var callbacks = replayCallbacks();
        var validation = new Validation();
        validateProviders(validation);
        callbacks.validate(validation);
        validation.throwIfInvalid();
        return callbacks.createQuery(
                Objects.requireNonNull(snapshotProvider),
                Objects.requireNonNull(eventsProvider),
                Objects.requireNonNull(deprecatedByProvider),
                Objects.requireNonNull(revertedEventProvider),
                Objects.requireNonNull(emptySnapshotProvider),
                Objects.requireNonNull(eventHandler));
    }

    private void validateProviders(Validation validation) {
        validation.require(Callback.SNAPSHOT_PROVIDER, snapshotProvider);
        validation.require(Callback.EVENTS_PROVIDER, eventsProvider);
        validation.require(Callback.DEPRECATED_BY_PROVIDER, deprecatedByProvider);
        validation.require(Callback.REVERTED_EVENT_PROVIDER, revertedEventProvider);
        validation.require(Callback.EMPTY_SNAPSHOT_PROVIDER, emptySnapshotProvider);
        validation.require(Callback.EVENT_HANDLER, eventHandler);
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
