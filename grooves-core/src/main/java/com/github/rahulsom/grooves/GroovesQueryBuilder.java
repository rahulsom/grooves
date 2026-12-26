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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Builds a {@link GroovesQuery}.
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

    GroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> toQuery() {
        ArrayList<String> exceptions = new ArrayList<>();
        checkNotNull(exceptions, snapshotProvider, "snapshotProvider is not set");
        checkNotNull(exceptions, emptySnapshotProvider, "emptySnapshotProvider is not set");
        checkNotNull(exceptions, eventsProvider, "eventsProvider is not set");
        checkNotNull(exceptions, exceptionHandler, "exceptionHandler is not set");
        checkNotNull(exceptions, eventHandler, "eventHandler is not set");
        checkNotNull(exceptions, eventClassifier, "eventClassifier is not set");
        checkNotNull(exceptions, applyMoreEventsPredicate, "applyMoreEventsPredicate is not set");
        checkNotNull(exceptions, deprecator, "deprecator is not set");
        checkNotNull(exceptions, eventVersionProvider, "eventVersionProvider is not set");
        checkNotNull(exceptions, snapshotVersionSetter, "snapshotVersionSetter is not set");
        checkNotNull(exceptions, deprecatedByProvider, "deprecatedByProvider is not set");
        checkNotNull(exceptions, revertedEventProvider, "revertedEventProvider is not set");
        checkNotNull(exceptions, eventIdProvider, "eventIdProvider is not set");

        if (exceptions.isEmpty()) {
            return new GroovesQueryImpl<>(
                    Objects.requireNonNull(snapshotProvider),
                    Objects.requireNonNull(emptySnapshotProvider),
                    Objects.requireNonNull(eventsProvider),
                    Objects.requireNonNull(applyMoreEventsPredicate),
                    Objects.requireNonNull(eventClassifier),
                    Objects.requireNonNull(deprecator),
                    Objects.requireNonNull(exceptionHandler),
                    Objects.requireNonNull(eventHandler),
                    Objects.requireNonNull(eventVersionProvider),
                    Objects.requireNonNull(snapshotVersionSetter),
                    Objects.requireNonNull(deprecatedByProvider),
                    Objects.requireNonNull(revertedEventProvider),
                    Objects.requireNonNull(eventIdProvider));
        } else {
            final var firstException = exceptions.removeFirst();
            final var illegalStateException = new IllegalStateException(firstException);
            exceptions.stream().map(IllegalStateException::new).forEach(illegalStateException::addSuppressed);

            throw illegalStateException;
        }
    }

    private void checkNotNull(List<String> exceptions, @Nullable Object function, String message) {
        if (function == null) {
            exceptions.add(message);
        }
    }
}
