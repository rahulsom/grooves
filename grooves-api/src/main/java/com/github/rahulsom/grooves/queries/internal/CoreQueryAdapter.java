package com.github.rahulsom.grooves.queries.internal;

import static io.reactivex.rxjava3.core.Flowable.fromPublisher;
import static org.reactivestreams.FlowAdapters.toFlowPublisher;
import static org.reactivestreams.FlowAdapters.toPublisher;

import com.github.rahulsom.grooves.DeprecatedByResult;
import com.github.rahulsom.grooves.EventApplyOutcome;
import com.github.rahulsom.grooves.EventType;
import com.github.rahulsom.grooves.ReactiveGroovesQueryBuilder;
import com.github.rahulsom.grooves.api.events.BaseEvent;
import com.github.rahulsom.grooves.api.events.DeprecatedBy;
import com.github.rahulsom.grooves.api.events.Deprecates;
import com.github.rahulsom.grooves.api.events.RevertEvent;
import com.github.rahulsom.grooves.api.snapshots.internal.BaseSnapshot;
import com.github.rahulsom.grooves.rx.ReactiveEventsProvider;
import com.github.rahulsom.grooves.rx.ReactiveSnapshotProvider;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Maybe;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Flow;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

/**
 * Bridges the legacy Publisher-based snapshot callbacks to the core replay engine.
 */
public final class CoreQueryAdapter {
    private CoreQueryAdapter() {}

    /**
     * Computes a snapshot from the supplied history, using the fallback to reload from the origin.
     *
     * @param query the legacy query callbacks
     * @param executor the event dispatcher
     * @param aggregate the aggregate being queried
     * @param initialSnapshot the snapshot preceding the supplied events
     * @param events the ordered event history
     * @param fromOrigin loads the empty snapshot and full history
     * @param redirect whether to follow a deprecation
     * @param redirectQuery computes the target snapshot using the legacy cutoff
     * @param <AggregateT> the aggregate type
     * @param <EventIdT> the event identifier type
     * @param <EventT> the event type
     * @param <SnapshotIdT> the snapshot identifier type
     * @param <SnapshotT> the snapshot type
     * @return the computed snapshot publisher
     */
    public static <
                    AggregateT,
                    EventIdT,
                    EventT extends BaseEvent<AggregateT, EventIdT, EventT>,
                    SnapshotIdT,
                    SnapshotT extends BaseSnapshot<AggregateT, SnapshotIdT, EventIdT, EventT>>
            Flowable<SnapshotT> computeSnapshot(
                    BaseQuery<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT> query,
                    QueryExecutor<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT, ?> executor,
                    AggregateT aggregate,
                    SnapshotT initialSnapshot,
                    List<EventT> events,
                    Supplier<Publisher<Pair<SnapshotT, List<EventT>>>> fromOrigin,
                    boolean redirect,
                    BiFunction<AggregateT, DeprecatedBy<AggregateT, EventIdT, EventT>, Publisher<SnapshotT>>
                            redirectQuery) {
        return replay(query, executor, aggregate, initialSnapshot, events, fromOrigin)
                .flatMap(result -> {
                    var snapshot = result.first();
                    var cursor = result.second();
                    if (cursor.isEmpty()) {
                        return Flowable.just(snapshot);
                    }
                    var lastEvent = cursor.get();
                    Utils.setLastEvent(snapshot, lastEvent);
                    if (redirect && lastEvent instanceof DeprecatedBy<AggregateT, EventIdT, EventT> marker) {
                        return fromPublisher(snapshot.getDeprecatedByObservable())
                                .flatMap(target -> fromPublisher(redirectQuery.apply(target, marker)))
                                .switchIfEmpty(Flowable.just(snapshot));
                    }
                    return Flowable.just(snapshot);
                });
    }

    static <
                    AggregateT,
                    EventIdT,
                    EventT extends BaseEvent<AggregateT, EventIdT, EventT>,
                    SnapshotIdT,
                    SnapshotT extends BaseSnapshot<AggregateT, SnapshotIdT, EventIdT, EventT>>
            Flowable<Pair<SnapshotT, Optional<EventT>>> replay(
                    BaseQuery<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT> query,
                    QueryExecutor<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT, ?> executor,
                    AggregateT aggregate,
                    SnapshotT initialSnapshot,
                    List<EventT> events,
                    Supplier<Publisher<Pair<SnapshotT, List<EventT>>>> fromOrigin) {
        return Flowable.defer(() -> {
            var replay = new Replay<>(query, executor, initialSnapshot, events, fromOrigin);
            return fromPublisher(toPublisher(replay.compute(aggregate)))
                    .map(snapshot -> new Pair<>(snapshot, replay.cursor))
                    .onErrorResumeNext(failure -> {
                        var cause = failure instanceof HandlerFailure
                                ? Objects.requireNonNull(failure.getCause())
                                : failure;
                        return cause instanceof EmptyOutcome ? Flowable.empty() : Flowable.error(cause);
                    });
        });
    }

    private static final class Replay<
                    AggregateT,
                    EventIdT,
                    EventT extends BaseEvent<AggregateT, EventIdT, EventT>,
                    SnapshotIdT,
                    SnapshotT extends BaseSnapshot<AggregateT, SnapshotIdT, EventIdT, EventT>>
            implements ReactiveSnapshotProvider<AggregateT, Optional<EventT>, SnapshotT>,
                    ReactiveEventsProvider<AggregateT, Optional<EventT>, SnapshotT, EventT> {
        private final BaseQuery<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT> query;
        private final QueryExecutor<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT, ?> executor;
        private final SnapshotT initialSnapshot;
        private final Supplier<Publisher<Pair<SnapshotT, List<EventT>>>> fromOrigin;
        private final Map<@Nullable EventIdT, EventT> eventsById = new HashMap<>();
        private final Map<BaseEvent<AggregateT, EventIdT, EventT>, Object> idlessEventIds = new IdentityHashMap<>();
        private final Map<EventT, Merge<AggregateT, EventIdT, EventT>> merges = new IdentityHashMap<>();
        private final List<EventT> events;
        private boolean originLoaded;
        private Optional<EventT> cursor = Optional.empty();

        Replay(
                BaseQuery<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT> query,
                QueryExecutor<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT, ?> executor,
                SnapshotT initialSnapshot,
                List<EventT> events,
                Supplier<Publisher<Pair<SnapshotT, List<EventT>>>> fromOrigin) {
            this.query = query;
            this.executor = executor;
            this.initialSnapshot = initialSnapshot;
            this.events = new ArrayList<>(events);
            events.forEach(event -> eventsById.putIfAbsent(event.getId(), event));
            this.fromOrigin = fromOrigin;
        }

        Flow.Publisher<SnapshotT> compute(AggregateT aggregate) {
            return ReactiveGroovesQueryBuilder.<AggregateT, Optional<EventT>, SnapshotT, EventT, Object>builder()
                    .eventClassifier(this::classify)
                    .eventIdProvider(this::eventId)
                    .eventVersionProvider(Optional::of)
                    .snapshotVersionSetter((snapshot, at) -> cursor = at)
                    .applyMoreEventsPredicate(query::shouldEventsBeApplied)
                    .exceptionHandler((exception, snapshot, event) -> {
                        throw new HandlerFailure(exception);
                    })
                    .deprecator((snapshot, event) -> query.addToDeprecates(
                            snapshot, Objects.requireNonNull(merges.get(event)).aggregate()))
                    .snapshotProvider(this)
                    .eventsProvider(this)
                    .deprecatedByProvider(this::counterpart)
                    .revertedEventProvider(
                            revert -> toFlowPublisher(Maybe.fromSupplier(() -> eventsById.get(revertedEventId(revert)))
                                    .toFlowable()))
                    .emptySnapshotProvider(this::emptySnapshot)
                    .eventHandler(this::apply)
                    .build()
                    .toQuery()
                    .computeSnapshot(aggregate, Optional.empty());
        }

        @Override
        public Flow.Publisher<SnapshotT> invoke(AggregateT aggregate, Optional<EventT> at) {
            initialSnapshot.setAggregate(aggregate);
            return toFlowPublisher(Flowable.just(initialSnapshot));
        }

        @Override
        public Flow.Publisher<EventT> invoke(
                List<AggregateT> aggregates, @Nullable Optional<EventT> at, SnapshotT snapshot) {
            return toFlowPublisher(Flowable.fromIterable(events));
        }

        @Override
        public boolean hasMergeFreePrefix(SnapshotT snapshot) {
            // The supplied snapshot-and-events pair has already passed the legacy reuse policy.
            return true;
        }

        private Flow.Publisher<SnapshotT> emptySnapshot(AggregateT owner) {
            cursor = Optional.empty();
            // Merge restarts reuse the history already loaded for this replay and its cursor.
            if (originLoaded) {
                var snapshot = query.createEmptySnapshot();
                snapshot.setAggregate(owner);
                return toFlowPublisher(Flowable.just(snapshot));
            }

            return toFlowPublisher(fromPublisher(fromOrigin.get())
                    .singleElement()
                    .map(pair -> {
                        var snapshot = pair.first();
                        snapshot.setAggregate(owner);
                        events.clear();
                        events.addAll(pair.second());
                        events.forEach(event -> eventsById.put(event.getId(), event));
                        originLoaded = true;
                        return snapshot;
                    })
                    .toFlowable());
        }

        @Override
        public boolean replayMergeHistory() {
            return true;
        }

        @Override
        public Optional<Flow.Publisher<EventT>> beforeMerge(EventT event) {
            var sourceEvents = merge(event)
                    .flatMapPublisher(merge -> fromPublisher(query.findEventsBefore((EventT) merge.converse())))
                    .doOnNext(source -> eventsById.putIfAbsent(source.getId(), source));
            return Optional.of(toFlowPublisher(sourceEvents));
        }

        private Flow.Publisher<DeprecatedByResult<AggregateT, Object>> counterpart(EventT event) {
            return toFlowPublisher(merge(event)
                    .map(merge -> new DeprecatedByResult<>(merge.aggregate(), eventId(merge.converse())))
                    .toFlowable());
        }

        private Object eventId(BaseEvent<AggregateT, EventIdT, EventT> event) {
            var id = event.getId();
            return id != null ? id : idlessEventIds.computeIfAbsent(event, ignored -> new Object());
        }

        private Maybe<Merge<AggregateT, EventIdT, EventT>> merge(EventT event) {
            return Maybe.defer(() -> {
                var cached = merges.get(event);
                if (cached != null) {
                    return Maybe.just(cached);
                }
                var deprecates = (Deprecates<AggregateT, EventIdT, EventT>) event;
                return fromPublisher(deprecates.getConverseObservable())
                        .singleElement()
                        .flatMap(converse -> fromPublisher(deprecates.getDeprecatedObservable())
                                .singleElement()
                                .map(deprecated -> new Merge<>(deprecated, converse)))
                        .switchIfEmpty(Maybe.error(EmptyOutcome::new))
                        .doOnSuccess(merge -> merges.put(event, merge));
            });
        }

        @Override
        public List<EventT> orderMergedEvents(List<EventT> history) {
            return history.stream()
                    .sorted(Comparator.comparing(BaseEvent::getTimestamp))
                    .toList();
        }

        private EventType classify(EventT event) {
            if (event instanceof RevertEvent<?, ?, ?>) {
                return EventType.Revert;
            }
            return event instanceof Deprecates<?, ?, ?> ? EventType.Deprecates : EventType.Normal;
        }

        private Flow.Publisher<EventApplyOutcome> apply(EventT event, SnapshotT snapshot) {
            if (event instanceof DeprecatedBy<AggregateT, EventIdT, EventT> marker) {
                return toFlowPublisher(fromPublisher(marker.getDeprecatorObservable())
                        .doOnNext(snapshot::setDeprecatedBy)
                        .ignoreElements()
                        .andThen(Flowable.just(EventApplyOutcome.CONTINUE)));
            }
            return toFlowPublisher(executor.applyEvent(query, snapshot, event)
                    .map(outcome -> EventApplyOutcome.valueOf(outcome.name()))
                    .switchIfEmpty(Flowable.error(EmptyOutcome::new)));
        }
    }

    static <AggregateT, EventIdT, EventT extends BaseEvent<AggregateT, EventIdT, EventT>> @Nullable
            EventT findRevertedEvent(EventT event, List<EventT> history) {
        var target = revertedEventId(event);
        return history.stream()
                .filter(candidate -> Objects.equals(target, candidate.getId()))
                .findFirst()
                .orElse(null);
    }

    private static <AggregateT, EventIdT, EventT extends BaseEvent<AggregateT, EventIdT, EventT>>
            EventIdT revertedEventId(EventT event) {
        return ((RevertEvent<AggregateT, EventIdT, EventT>) event).getRevertedEventId();
    }

    private record Merge<AggregateT, EventIdT, EventT>(
            AggregateT aggregate, DeprecatedBy<AggregateT, EventIdT, EventT> converse) {}

    private static final class HandlerFailure extends RuntimeException {
        HandlerFailure(Exception cause) {
            super(cause);
        }
    }

    private static final class EmptyOutcome extends RuntimeException {}
}
