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
import java.util.EnumMap;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

final class QueryBuilderSupport {
    private QueryBuilderSupport() {}

    record ReplayCallbacks<VersionOrTimestampT, SnapshotT, EventT, EventIdT>(
            @Nullable ApplyMoreEventsPredicate<SnapshotT> applyMoreEventsPredicate,
            @Nullable EventClassifier<EventT> eventClassifier,
            @Nullable Deprecator<SnapshotT, EventT> deprecator,
            @Nullable ExceptionHandler<SnapshotT, EventT> exceptionHandler,
            @Nullable EventVersioner<EventT, VersionOrTimestampT> eventVersionProvider,
            @Nullable SnapshotVersioner<SnapshotT, VersionOrTimestampT> snapshotVersionSetter,
            @Nullable EventIdProvider<EventT, EventIdT> eventIdProvider) {
        void validate(Validation validation) {
            validation.require(Callback.EXCEPTION_HANDLER, exceptionHandler);
            validation.require(Callback.EVENT_CLASSIFIER, eventClassifier);
            validation.require(Callback.APPLY_MORE_EVENTS_PREDICATE, applyMoreEventsPredicate);
            validation.require(Callback.DEPRECATOR, deprecator);
            validation.require(Callback.EVENT_VERSION_PROVIDER, eventVersionProvider);
            validation.require(Callback.SNAPSHOT_VERSION_SETTER, snapshotVersionSetter);
            validation.require(Callback.EVENT_ID_PROVIDER, eventIdProvider);
        }

        <AggregateT> GroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> createQuery(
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
    }

    // Declaration order determines the primary and suppressed validation errors.
    enum Callback {
        SNAPSHOT_PROVIDER("snapshotProvider"),
        EMPTY_SNAPSHOT_PROVIDER("emptySnapshotProvider"),
        EVENTS_PROVIDER("eventsProvider"),
        EXCEPTION_HANDLER("exceptionHandler"),
        EVENT_HANDLER("eventHandler"),
        EVENT_CLASSIFIER("eventClassifier"),
        APPLY_MORE_EVENTS_PREDICATE("applyMoreEventsPredicate"),
        DEPRECATOR("deprecator"),
        EVENT_VERSION_PROVIDER("eventVersionProvider"),
        SNAPSHOT_VERSION_SETTER("snapshotVersionSetter"),
        DEPRECATED_BY_PROVIDER("deprecatedByProvider"),
        REVERTED_EVENT_PROVIDER("revertedEventProvider"),
        EVENT_ID_PROVIDER("eventIdProvider");

        private final String setter;

        Callback(String setter) {
            this.setter = setter;
        }
    }

    static final class Validation {
        private final EnumMap<Callback, String> exceptions = new EnumMap<>(Callback.class);

        void require(Callback callbackType, @Nullable Object callback) {
            if (callback == null) {
                exceptions.put(callbackType, callbackType.setter + " is not set");
            }
        }

        void requireEither(
                Callback callbackType, @Nullable Object callback, @Nullable Object fallback, String fallbackSetter) {
            if (callback == null && fallback == null) {
                exceptions.put(callbackType, callbackType.setter + " or " + fallbackSetter + " is not set");
            }
        }

        void throwIfInvalid() {
            var messages = exceptions.values().iterator();
            if (messages.hasNext()) {
                var failure = new IllegalStateException(messages.next());
                messages.forEachRemaining(message -> failure.addSuppressed(new IllegalStateException(message)));
                throw failure;
            }
        }
    }
}
