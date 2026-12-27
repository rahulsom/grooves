package com.github.rahulsom.grooves.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.formal.ReactiveReplayState;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ReactiveReplayConformanceTest {
    private static final int SUCCESS = 1;
    private static final int FAILURE = 2;
    private static final int INVALID = 3;
    private static final int CANCEL_IMMEDIATELY = 4;
    private static final int CANCEL_BEFORE_ATTACH = 5;
    private static final int INVALID_BEFORE_ATTACH = 6;
    private static final int COMPLETION_RACE = 7;
    private static final int CANCEL_ON_NEXT = 8;
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    @Test
    void matchesTlcSignalsAndUpstreamCancellation() throws Exception {
        try (var states = ReactiveReplayState.stream()) {
            var expected = states.filter(ReactiveReplayState::done)
                    .collect(Collectors.groupingBy(
                            ReactiveReplayState::scenario, Collectors.mapping(Outcome::from, Collectors.toSet())));
            assertThat(expected.keySet())
                    .containsExactlyInAnyOrder(
                            SUCCESS,
                            FAILURE,
                            INVALID,
                            CANCEL_IMMEDIATELY,
                            CANCEL_BEFORE_ATTACH,
                            INVALID_BEFORE_ATTACH,
                            COMPLETION_RACE,
                            CANCEL_ON_NEXT);
            for (var entry : expected.entrySet()) {
                int scenario = entry.getKey();
                int attempts = scenario == COMPLETION_RACE ? 16 : 1;
                for (int i = 0; i < attempts; i++) {
                    assertThat(entry.getValue())
                            .as("TLC outcomes for scenario %s", scenario)
                            .contains(runScenario(scenario));
                }
            }
        }
    }

    private static Outcome runScenario(int scenario) throws Exception {
        var load = new ControlledLoad();
        var downstream = new Downstream(scenario);
        QuerySubscription.publisher(scope -> scope.one(() -> load)).subscribe(downstream);

        if (scenario == INVALID) {
            downstream.terminal.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        } else if (scenario != CANCEL_IMMEDIATELY) {
            var pending = load.pending.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            runProvider(scenario, downstream.subscription, pending, load);
            assertThat(pending.worker().join(TIMEOUT)).as("query worker exited").isTrue();
        }
        assertThat(downstream.signals).startsWith("subscribe");
        assertThat(downstream.signals.stream()
                        .filter(signal -> signal.equals("terminal"))
                        .count())
                .isLessThanOrEqualTo(1);
        if (downstream.terminal.isDone()) {
            assertThat(downstream.signals).endsWith("terminal");
        }

        return new Outcome(
                load.invocations.get(),
                downstream.values.get(),
                downstream.terminal.getNow(0),
                load.cancellations.get() != 0);
    }

    private static void runProvider(
            int scenario, Flow.Subscription downstream, PendingLoad pending, ControlledLoad load) throws Exception {
        if (scenario == CANCEL_BEFORE_ATTACH || scenario == INVALID_BEFORE_ATTACH) {
            if (scenario == CANCEL_BEFORE_ATTACH) {
                downstream.cancel();
            } else {
                downstream.request(0);
            }
            assertThat(pending.worker().join(TIMEOUT))
                    .as("released before upstream onSubscribe")
                    .isTrue();
            pending.subscriber().onSubscribe(load);
            assertThat(load.requests.get()).as("demand on a late subscription").isZero();
            return;
        }

        pending.subscriber().onSubscribe(load);
        assertThat(load.requests.get()).isEqualTo(1);
        if (scenario == FAILURE) {
            pending.subscriber().onError(new IllegalStateException("provider failed"));
        } else if (scenario == COMPLETION_RACE) {
            var completion = Thread.startVirtualThread(pending::complete);
            downstream.cancel();
            assertThat(completion.join(TIMEOUT)).isTrue();
        } else {
            pending.complete();
        }
    }

    private record Outcome(int loads, int values, int terminal, boolean upstreamCancelled) {
        static Outcome from(ReactiveReplayState state) {
            return new Outcome(state.loads(), state.values(), state.terminal(), state.cancelledUpstream());
        }
    }

    private record PendingLoad(Flow.Subscriber<? super Integer> subscriber, Thread worker) {
        void complete() {
            subscriber.onNext(42);
            subscriber.onComplete();
        }
    }

    private static final class ControlledLoad implements Flow.Publisher<Integer>, Flow.Subscription {
        private final CompletableFuture<PendingLoad> pending = new CompletableFuture<>();
        private final AtomicInteger invocations = new AtomicInteger();
        private final AtomicInteger requests = new AtomicInteger();
        private final AtomicInteger cancellations = new AtomicInteger();

        @Override
        public void subscribe(Flow.Subscriber<? super Integer> subscriber) {
            invocations.incrementAndGet();
            pending.complete(new PendingLoad(subscriber, Thread.currentThread()));
        }

        @Override
        public void request(long demand) {
            requests.incrementAndGet();
        }

        @Override
        public void cancel() {
            cancellations.incrementAndGet();
        }
    }

    private static final class Downstream implements Flow.Subscriber<Integer> {
        private final int scenario;
        private final List<String> signals = new CopyOnWriteArrayList<>();
        private final AtomicInteger values = new AtomicInteger();
        private final CompletableFuture<Integer> terminal = new CompletableFuture<>();
        private Flow.Subscription subscription;

        Downstream(int scenario) {
            this.scenario = scenario;
        }

        @Override
        public void onSubscribe(Flow.Subscription value) {
            subscription = value;
            signals.add("subscribe");
            if (scenario == INVALID) {
                value.request(0);
            } else if (scenario == CANCEL_IMMEDIATELY) {
                value.cancel();
                value.request(1);
            } else {
                value.request(1);
                value.request(2);
            }
        }

        @Override
        public void onNext(Integer value) {
            assertThat(value).isEqualTo(42);
            signals.add("value");
            values.incrementAndGet();
            if (scenario == CANCEL_ON_NEXT) {
                subscription.cancel();
            }
        }

        @Override
        public void onError(Throwable error) {
            signals.add("terminal");
            terminal.complete(error instanceof IllegalArgumentException ? 2 : 3);
        }

        @Override
        public void onComplete() {
            signals.add("terminal");
            terminal.complete(1);
        }
    }
}
