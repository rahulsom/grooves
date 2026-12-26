package com.github.rahulsom.grooves.queries.internal;

import static io.reactivex.rxjava3.core.Flowable.fromPublisher;
import static org.reactivestreams.FlowAdapters.toFlowPublisher;
import static org.reactivestreams.FlowAdapters.toPublisher;

import com.github.rahulsom.grooves.DeprecatedByResult;
import com.github.rahulsom.grooves.EventApplyOutcome;
import com.github.rahulsom.grooves.EventType;
import com.github.rahulsom.grooves.GroovesQueryBuilder;
import com.github.rahulsom.grooves.api.events.BaseEvent;
import com.github.rahulsom.grooves.api.events.DeprecatedBy;
import com.github.rahulsom.grooves.api.events.Deprecates;
import com.github.rahulsom.grooves.api.events.RevertEvent;
import com.github.rahulsom.grooves.api.snapshots.internal.BaseSnapshot;
import com.github.rahulsom.grooves.rx.ReactiveEventsProvider;
import com.github.rahulsom.grooves.rx.ReactiveSnapshotProvider;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.exceptions.Exceptions;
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
     * @param <A> the aggregate type
     * @param <I> the event identifier type
     * @param <E> the event type
     * @param <S> the snapshot identifier type
     * @param <T> the snapshot type
     * @return the computed snapshot publisher
     */
    public static <A, I, E extends BaseEvent<A, I, E>, S, T extends BaseSnapshot<A, S, I, E>>
            Flowable<T> computeSnapshot(
                    BaseQuery<A, I, E, S, T> query,
                    QueryExecutor<A, I, E, S, T, ?> executor,
                    A aggregate,
                    T initialSnapshot,
                    List<E> events,
                    Supplier<Publisher<Pair<T, List<E>>>> fromOrigin,
                    boolean redirect,
                    BiFunction<A, DeprecatedBy<A, I, E>, Publisher<T>> redirectQuery) {
        return replay(query, executor, aggregate, initialSnapshot, events, fromOrigin)
                .flatMap(result -> {
                    var snapshot = result.first();
                    var history = result.second();
                    if (history.isEmpty()) {
                        return Flowable.just(snapshot);
                    }
                    var lastEvent = history.getLast();
                    Utils.setLastEvent(snapshot, lastEvent);
                    if (redirect && lastEvent instanceof DeprecatedBy<A, I, E> marker) {
                        return fromPublisher(snapshot.getDeprecatedByObservable())
                                .flatMap(target -> fromPublisher(redirectQuery.apply(target, marker)))
                                .switchIfEmpty(Flowable.just(snapshot));
                    }
                    return Flowable.just(snapshot);
                });
    }

    static <A, I, E extends BaseEvent<A, I, E>, S, T extends BaseSnapshot<A, S, I, E>>
            Flowable<Pair<T, List<E>>> replay(
                    BaseQuery<A, I, E, S, T> query,
                    QueryExecutor<A, I, E, S, T, ?> executor,
                    A aggregate,
                    T initialSnapshot,
                    List<E> events,
                    Supplier<Publisher<Pair<T, List<E>>>> fromOrigin) {
        return Flowable.defer(() -> {
            var replay = new Replay<>(query, executor, initialSnapshot, events, fromOrigin);
            return fromPublisher(toPublisher(replay.compute(aggregate)))
                    .map(snapshot -> new Pair<>(snapshot, replay.events))
                    .onErrorResumeNext(
                            failure -> failure instanceof EmptyOutcome ? Flowable.empty() : Flowable.error(failure));
        });
    }

    private static final class Replay<A, I, E extends BaseEvent<A, I, E>, S, T extends BaseSnapshot<A, S, I, E>>
            implements ReactiveSnapshotProvider<A, Long, T>, ReactiveEventsProvider<A, Long, T, E> {
        private final BaseQuery<A, I, E, S, T> query;
        private final QueryExecutor<A, I, E, S, T, ?> executor;
        private final T initialSnapshot;
        private final Supplier<Publisher<Pair<T, List<E>>>> fromOrigin;
        private final Map<@Nullable I, E> eventsById = new HashMap<>();
        private final Map<E, Merge<A, I, E>> merges = new IdentityHashMap<>();
        private List<E> events;

        Replay(
                BaseQuery<A, I, E, S, T> query,
                QueryExecutor<A, I, E, S, T, ?> executor,
                T initialSnapshot,
                List<E> events,
                Supplier<Publisher<Pair<T, List<E>>>> fromOrigin) {
            this.query = query;
            this.executor = executor;
            this.initialSnapshot = initialSnapshot;
            this.events = events;
            events.forEach(event -> eventsById.putIfAbsent(event.getId(), event));
            this.fromOrigin = fromOrigin;
        }

        Flow.Publisher<T> compute(A aggregate) {
            return GroovesQueryBuilder.<A, Long, T, E, I>builder()
                    .eventClassifier(this::classify)
                    .eventIdProvider(BaseEvent::getId)
                    .eventVersionProvider(BaseEvent::getPosition)
                    .snapshotVersionSetter((snapshot, at) -> {})
                    .applyMoreEventsPredicate(query::shouldEventsBeApplied)
                    .exceptionHandler((exception, snapshot, event) -> {
                        throw Exceptions.propagate(exception);
                    })
                    .deprecator((snapshot, event) -> query.addToDeprecates(
                            snapshot, Objects.requireNonNull(merges.get(event)).aggregate()))
                    .build()
                    .toReactiveQuery(
                            this,
                            this,
                            this::counterpart,
                            revert -> toFlowPublisher(Maybe.fromSupplier(() -> eventsById.get(revertedEventId(revert)))
                                    .toFlowable()),
                            this::reload,
                            this::apply)
                    .computeSnapshot(aggregate, Long.MAX_VALUE);
        }

        @Override
        public Flow.Publisher<T> invoke(A aggregate, Long version) {
            initialSnapshot.setAggregate(aggregate);
            return toFlowPublisher(Flowable.just(initialSnapshot));
        }

        @Override
        public Flow.Publisher<E> invoke(List<A> aggregates, @Nullable Long version, T snapshot) {
            return toFlowPublisher(Flowable.fromIterable(events));
        }

        @Override
        public boolean hasMergeFreePrefix(T snapshot) {
            // The supplied snapshot-and-events pair has already passed the legacy reuse policy.
            return true;
        }

        private Flow.Publisher<T> reload(A owner) {
            return toFlowPublisher(fromPublisher(fromOrigin.get()).take(1).map(pair -> {
                var snapshot = pair.first();
                snapshot.setAggregate(owner);
                events = pair.second();
                eventsById.clear();
                events.forEach(event -> eventsById.putIfAbsent(event.getId(), event));
                return snapshot;
            }));
        }

        @Override
        public Optional<Flow.Publisher<E>> beforeMerge(E event) {
            var sourceEvents = merge(event)
                    .flatMapPublisher(merge -> fromPublisher(query.findEventsBefore((E) merge.converse())))
                    .doOnNext(source -> eventsById.putIfAbsent(source.getId(), source));
            return Optional.of(toFlowPublisher(sourceEvents));
        }

        private Flow.Publisher<DeprecatedByResult<A, I>> counterpart(E event) {
            return toFlowPublisher(merge(event)
                    .map(merge -> new DeprecatedByResult<>(
                            merge.aggregate(),
                            Objects.requireNonNull(merge.converse().getId())))
                    .toFlowable());
        }

        private Maybe<Merge<A, I, E>> merge(E event) {
            return Maybe.defer(() -> {
                var cached = merges.get(event);
                if (cached != null) {
                    return Maybe.just(cached);
                }
                var deprecates = (Deprecates<A, I, E>) event;
                return fromPublisher(deprecates.getConverseObservable())
                        .firstElement()
                        .flatMap(converse -> fromPublisher(deprecates.getDeprecatedObservable())
                                .firstElement()
                                .map(deprecated -> new Merge<>(deprecated, converse)))
                        .switchIfEmpty(Maybe.error(EmptyOutcome::new))
                        .doOnSuccess(merge -> merges.put(event, merge));
            });
        }

        @Override
        public List<E> orderMergedEvents(List<E> history) {
            return history.stream()
                    .sorted(Comparator.comparing(BaseEvent::getTimestamp))
                    .toList();
        }

        private EventType classify(E event) {
            if (event instanceof RevertEvent<?, ?, ?>) {
                return EventType.Revert;
            }
            return event instanceof Deprecates<?, ?, ?> ? EventType.Deprecates : EventType.Normal;
        }

        private Flow.Publisher<EventApplyOutcome> apply(E event, T snapshot) {
            if (event instanceof DeprecatedBy<A, I, E> marker) {
                return toFlowPublisher(fromPublisher(marker.getDeprecatorObservable())
                        .doOnNext(snapshot::setDeprecatedBy)
                        .ignoreElements()
                        .andThen(Flowable.just(EventApplyOutcome.CONTINUE)));
            }
            return toFlowPublisher(executor.applyEvent(query, snapshot, event)
                    .take(1)
                    .map(outcome -> EventApplyOutcome.valueOf(outcome.name()))
                    .switchIfEmpty(Flowable.error(EmptyOutcome::new)));
        }
    }

    static <A, I, E extends BaseEvent<A, I, E>> @Nullable E findRevertedEvent(E event, List<E> history) {
        var target = revertedEventId(event);
        return history.stream()
                .filter(candidate -> Objects.equals(target, candidate.getId()))
                .findFirst()
                .orElse(null);
    }

    private static <A, I, E extends BaseEvent<A, I, E>> I revertedEventId(E event) {
        return ((RevertEvent<A, I, E>) event).getRevertedEventId();
    }

    private record Merge<A, I, E>(A aggregate, DeprecatedBy<A, I, E> converse) {}

    private static final class EmptyOutcome extends RuntimeException {}
}
