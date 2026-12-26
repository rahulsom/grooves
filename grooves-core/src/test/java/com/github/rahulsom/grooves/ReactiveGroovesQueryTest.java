package com.github.rahulsom.grooves;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.github.rahulsom.grooves.functions.ExceptionHandler;
import com.github.rahulsom.grooves.rx.ReactiveEventsProvider;
import com.github.rahulsom.grooves.rx.ReactiveSnapshotProvider;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.Flow.Subscription;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ReactiveGroovesQueryTest {

    @Test
    void sharesReplayConfigurationAcrossBlockingAndReactiveQueries() throws Exception {
        var configuration = builder()
                .snapshotProvider((aggregate, at) -> null)
                .eventsProvider((aggregates, at, snapshot) -> Stream.of(1, 2))
                .deprecatedByProvider(event -> new DeprecatedByResult<>("target", 2))
                .revertedEventProvider(event -> event)
                .eventHandler((event, snapshot) -> {
                    snapshot.add(event * 10);
                    return EventApplyOutcome.CONTINUE;
                })
                .eventClassifier(event -> EventType.Normal)
                .build();

        var blockingSnapshot = configuration.toQuery().computeSnapshot("aggregate", 2);
        var reactive = configuration.toReactiveQuery(
                (aggregate, at) -> publish(List.of()),
                (aggregates, at, snapshot) -> publish(List.of(1, 2)),
                event -> publish(List.of()),
                event -> publish(List.of()));
        var subscriber = subscribe(reactive.computeSnapshot("aggregate", 2));
        subscriber.subscription().request(1);

        assertThat(blockingSnapshot).containsExactly(10, 20);
        assertThat(subscriber.result.get(5, TimeUnit.SECONDS)).containsExactly(blockingSnapshot);
    }

    @Test
    void computesOneSnapshotPerSubscriptionAfterDemand() throws Exception {
        var loads = new AtomicInteger();
        var result = builder()
                .build()
                .toReactiveQuery(
                        (aggregate, at) -> {
                            loads.incrementAndGet();
                            return publish(List.of());
                        },
                        (aggregates, at, snapshot) -> publish(List.of(1, 2, 3)),
                        event -> publish(List.of()),
                        event -> publish(List.of(2)))
                .computeSnapshot("aggregate", 3);

        var first = subscribe(result);
        var second = subscribe(result);
        assertThat(loads.get()).isZero();

        first.subscription().request(1);
        first.subscription().request(5);
        second.subscription().request(1);

        var firstSnapshot = first.result.get(5, TimeUnit.SECONDS);
        var secondSnapshot = second.result.get(5, TimeUnit.SECONDS);
        assertThat(firstSnapshot).containsExactly(List.of(1));
        assertThat(secondSnapshot).containsExactly(List.of(1));
        assertThat(secondSnapshot.getFirst()).isNotSameAs(firstSnapshot.getFirst());
        assertThat(loads.get()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void selectsReplayRangeAfterTheIndexedMergeCheckCompletes(boolean hasMergeEvents) throws Exception {
        var requested = new CompletableFuture<Void>();
        var answer = new CompletableFuture<Boolean>();
        var replayStarts = new CopyOnWriteArrayList<List<Integer>>();
        var events = new ReactiveEventsProvider<String, Integer, List<Integer>, Integer>() {
            @Override
            public Flow.Publisher<Integer> invoke(
                    List<String> aggregates, @Nullable Integer at, List<Integer> lastSnapshot) {
                replayStarts.add(List.copyOf(lastSnapshot));
                return publish(lastSnapshot.isEmpty() ? List.of(1, 2) : List.of(2));
            }

            @Override
            public Optional<Flow.Publisher<Boolean>> hasMergeEvents(String aggregate, @Nullable Integer at) {
                return Optional.of(subscriber -> subscriber.onSubscribe(new Subscription() {
                    @Override
                    public void request(long demand) {
                        answer.thenAccept(found -> {
                            subscriber.onNext(found);
                            subscriber.onComplete();
                        });
                        requested.complete(null);
                    }

                    @Override
                    public void cancel() {
                        answer.cancel(false);
                    }
                }));
            }
        };
        var reactive = builder()
                .build()
                .toReactiveQuery(
                        (aggregate, at) -> publish(List.of(new ArrayList<>(List.of(10)))),
                        events,
                        event -> publish(List.of()),
                        event -> publish(List.of()));

        var subscriber = subscribe(reactive.computeSnapshot("aggregate", 2));
        subscriber.subscription().request(1);
        requested.get(5, TimeUnit.SECONDS);
        assertThat(replayStarts).isEmpty();

        answer.complete(hasMergeEvents);

        assertThat(subscriber.result.get(5, TimeUnit.SECONDS)).containsExactly(List.of(hasMergeEvents ? 1 : 10, 2));
        assertThat(replayStarts).containsExactly(hasMergeEvents ? List.of() : List.of(10));
    }

    @Test
    void replaysFromScratchWhenARevertTargetsACachedEvent() throws Exception {
        var loads = new ArrayList<List<Integer>>();
        var result = builder()
                .build()
                .toReactiveQuery(
                        new ReactiveSnapshotProvider<>() {
                            @Override
                            public Flow.Publisher<List<Integer>> invoke(String aggregate, Integer at) {
                                return publish(List.of(new ArrayList<>(List.of(1, 2))));
                            }

                            @Override
                            public boolean hasMergeFreePrefix(List<Integer> snapshot) {
                                return true;
                            }
                        },
                        (aggregates, at, snapshot) -> {
                            loads.add(List.copyOf(snapshot));
                            return publish(snapshot.isEmpty() ? List.of(1, 2, 3) : List.of(3));
                        },
                        event -> publish(List.of()),
                        event -> publish(List.of(2)))
                .computeSnapshot("aggregate", 3);

        var subscriber = subscribe(result);
        subscriber.subscription().request(1);

        assertThat(subscriber.result.get(5, TimeUnit.SECONDS)).containsExactly(List.of(1));
        assertThat(loads).containsExactly(List.of(1, 2), List.of());
    }

    @Test
    void publishesRedirectFromAsynchronouslyLoadedCounterpart() throws Exception {
        var result = builder()
                .eventClassifier(event -> event == 3 ? EventType.DeprecatedBy : EventType.Deprecates)
                .build()
                .toReactiveQuery(
                        (aggregate, at) -> publish(List.of()),
                        (aggregates, at, snapshot) -> publish(List.of(aggregates.contains("target") ? 4 : 3)),
                        event -> publish(List.of(new DeprecatedByResult<>("target", 4))),
                        event -> publish(List.of()))
                .computeSnapshot("source", 3, false);

        var subscriber = subscribe(result);
        subscriber.subscription().request(1);

        assertThat(subscriber.result.get(5, TimeUnit.SECONDS))
                .containsExactly(new GroovesResult.Redirect<>("target", 4));
    }

    @Test
    void propagatesTheProviderFailure() {
        var failure = new IOException("event history unavailable");
        var result = builder()
                .build()
                .toReactiveQuery(
                        (aggregate, at) -> publish(List.of()),
                        (aggregates, at, snapshot) -> subscriber -> subscriber.onSubscribe(new Flow.Subscription() {
                            @Override
                            public void request(long demand) {
                                subscriber.onError(failure);
                            }

                            @Override
                            public void cancel() {
                                // This test publisher terminates as soon as it signals the failure.
                            }
                        }),
                        event -> publish(List.of()),
                        event -> publish(List.of()))
                .computeSnapshot("aggregate", 3);

        var subscriber = subscribe(result);
        subscriber.subscription().request(1);

        var error = assertThrows(ExecutionException.class, () -> subscriber.result.get(5, TimeUnit.SECONDS));
        assertThat(error.getCause()).isSameAs(failure);
    }

    @Test
    void signalsAnErrorThrownByAProviderFactory() {
        var failure = new AssertionError("snapshot lookup failed");
        var reactive = builder()
                .build()
                .toReactiveQuery(
                        (aggregate, at) -> {
                            throw failure;
                        },
                        (aggregates, at, snapshot) -> publish(List.of()),
                        event -> publish(List.of()),
                        event -> publish(List.of()));

        var subscriber = subscribe(reactive.computeSnapshot("aggregate", 1));
        subscriber.subscription().request(1);

        var error = assertThrows(ExecutionException.class, () -> subscriber.result.get(5, TimeUnit.SECONDS));
        assertThat(error.getCause()).isSameAs(failure);
    }

    @Test
    void signalsAnErrorThrownByAReplayCallback() {
        var failure = new AssertionError("event application failed");
        var reactive = builder()
                .eventHandler((event, snapshot) -> {
                    throw failure;
                })
                .build()
                .toReactiveQuery(
                        (aggregate, at) -> publish(List.of()),
                        (aggregates, at, snapshot) -> publish(List.of(1)),
                        event -> publish(List.of()),
                        event -> publish(List.of()));

        var subscriber = subscribe(reactive.computeSnapshot("aggregate", 1));
        subscriber.subscription().request(1);

        var error = assertThrows(ExecutionException.class, () -> subscriber.result.get(5, TimeUnit.SECONDS));
        assertThat(error.getCause()).isSameAs(failure);
    }

    @Test
    void recoversFromTheOriginalAsyncHandlerException() throws Exception {
        var failure = new IOException("event application failed");
        var query = failingEventQuery(failure, (error, snapshot, event) -> {
            assertThat(error).isSameAs(failure);
            snapshot.add(event);
            return EventApplyOutcome.CONTINUE;
        });
        var subscriber = subscribe(query.computeSnapshot("aggregate", 1));
        subscriber.subscription().request(1);

        assertThat(subscriber.result.get(5, TimeUnit.SECONDS)).containsExactly(List.of(1));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void propagatesAsyncHandlerErrorsAndCancellationWithoutRecovery(boolean cancelled) throws Exception {
        Throwable failure =
                cancelled ? new CancellationException("handler cancelled") : new AssertionError("handler failed");
        var query = failingEventQuery(failure, (error, snapshot, event) -> {
            throw new AssertionError("The exception handler should not run", error);
        });
        var subscriber = subscribe(query.computeSnapshot("aggregate", 1));
        subscriber.subscription().request(1);

        assertThat(subscriber.result.handle((result, error) -> error).get(5, TimeUnit.SECONDS))
                .isSameAs(failure);
    }

    private static ReactiveGroovesQuery<String, Integer, List<Integer>> failingEventQuery(
            Throwable failure, ExceptionHandler<List<Integer>, Integer> recover) {
        return builder()
                .exceptionHandler(recover)
                .build()
                .toReactiveQuery(
                        (aggregate, at) -> publish(List.of()),
                        (aggregates, at, snapshot) -> publish(List.of(1)),
                        event -> publish(List.of()),
                        event -> publish(List.of()),
                        aggregate -> publish(List.of(new ArrayList<Integer>())),
                        (event, snapshot) -> subscriber -> subscriber.onSubscribe(new Flow.Subscription() {
                            @Override
                            public void request(long demand) {
                                Thread.startVirtualThread(() -> subscriber.onError(failure));
                            }

                            @Override
                            public void cancel() {
                                // This test publisher emits a terminal error.
                            }
                        }));
    }

    @Test
    void cancelsAnInFlightLoad() throws Exception {
        var requested = new CompletableFuture<Void>();
        var cancelled = new CompletableFuture<Void>();
        var result = builder()
                .build()
                .toReactiveQuery(
                        (aggregate, at) -> publish(List.of()),
                        (aggregates, at, snapshot) -> subscriber -> subscriber.onSubscribe(new Flow.Subscription() {
                            @Override
                            public void request(long demand) {
                                requested.complete(null);
                            }

                            @Override
                            public void cancel() {
                                cancelled.complete(null);
                            }
                        }),
                        event -> publish(List.of()),
                        event -> publish(List.of()))
                .computeSnapshot("aggregate", 3);

        var subscriber = subscribe(result);
        subscriber.subscription().request(1);
        requested.get(5, TimeUnit.SECONDS);
        subscriber.subscription().cancel();

        cancelled.get(5, TimeUnit.SECONDS);
        assertThat(subscriber.result.isDone()).isFalse();
    }

    @Test
    void rejectsInvalidDemandWithoutLoadingData() {
        var loads = new AtomicInteger();
        var result = builder()
                .build()
                .toReactiveQuery(
                        (aggregate, at) -> {
                            loads.incrementAndGet();
                            return publish(List.of());
                        },
                        (aggregates, at, snapshot) -> publish(List.of()),
                        event -> publish(List.of()),
                        event -> publish(List.of()))
                .computeSnapshot("aggregate", 3);

        var subscriber = subscribe(result);
        subscriber.subscription().request(0);

        var error = assertThrows(ExecutionException.class, () -> subscriber.result.get(5, TimeUnit.SECONDS));
        assertThat(error.getCause()).isInstanceOf(IllegalArgumentException.class);
        assertThat(loads.get()).isZero();
    }

    private static GroovesQueryBuilder.GroovesQueryBuilderBuilder<String, Integer, List<Integer>, Integer, Integer>
            builder() {
        return GroovesQueryBuilder.<String, Integer, List<Integer>, Integer, Integer>builder()
                .emptySnapshotProvider(aggregate -> new ArrayList<>())
                .applyMoreEventsPredicate(snapshot -> true)
                .deprecator((snapshot, event) -> {})
                .exceptionHandler((error, snapshot, event) -> EventApplyOutcome.CONTINUE)
                .eventHandler((event, snapshot) -> {
                    snapshot.add(event);
                    return EventApplyOutcome.CONTINUE;
                })
                .eventClassifier(event -> event == 3 ? EventType.Revert : EventType.Normal)
                .eventVersionProvider(event -> event)
                .snapshotVersionSetter((snapshot, version) -> {})
                .eventIdProvider(event -> event);
    }

    private static <T> Flow.Publisher<T> publish(List<T> values) {
        return subscriber -> subscriber.onSubscribe(new Flow.Subscription() {
            private volatile boolean cancelled;

            @Override
            public void request(long demand) {
                Thread.startVirtualThread(() -> {
                    for (var value : values) {
                        if (cancelled) {
                            return;
                        }
                        subscriber.onNext(value);
                    }
                    if (!cancelled) {
                        subscriber.onComplete();
                    }
                });
            }

            @Override
            public void cancel() {
                cancelled = true;
            }
        });
    }

    private static <T> ResultSubscriber<T> subscribe(Flow.Publisher<T> publisher) {
        var subscriber = new ResultSubscriber<T>();
        publisher.subscribe(subscriber);
        return subscriber;
    }

    private static final class ResultSubscriber<T> implements Flow.Subscriber<T> {
        private final List<T> values = new ArrayList<>();
        private final CompletableFuture<List<T>> result = new CompletableFuture<>();
        private @Nullable Subscription subscription;

        Subscription subscription() {
            return Objects.requireNonNull(subscription);
        }

        @Override
        public void onSubscribe(Flow.Subscription value) {
            subscription = value;
        }

        @Override
        public void onNext(T value) {
            values.add(value);
        }

        @Override
        public void onError(Throwable error) {
            result.completeExceptionally(error);
        }

        @Override
        public void onComplete() {
            result.complete(List.copyOf(values));
        }
    }
}
