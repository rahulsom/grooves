package com.github.rahulsom.grooves.impl;

import java.util.Objects;
import java.util.concurrent.Flow;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** Runs one replay after demand and serializes all result signals on its virtual thread. */
final class QuerySubscription<T> implements Flow.Subscription {
    private enum State {
        WAITING,
        REQUESTED,
        INVALID_DEMAND,
        CANCELLED,
        TERMINATED
    }

    private final Flow.Subscriber<? super T> downstream;
    private final Function<PublisherLoad.Scope, T> compute;
    private final PublisherLoad.Scope loads = new PublisherLoad.Scope();
    private State state = State.WAITING;
    private boolean subscribed;
    private boolean started;

    private QuerySubscription(Flow.Subscriber<? super T> downstream, Function<PublisherLoad.Scope, T> compute) {
        this.downstream = Objects.requireNonNull(downstream);
        this.compute = compute;
    }

    static <T> Flow.Publisher<T> publisher(Function<PublisherLoad.Scope, T> compute) {
        return downstream -> {
            var subscription = new QuerySubscription<>(downstream, compute);
            try {
                downstream.onSubscribe(subscription);
            } catch (Exception failure) {
                subscription.cancel();
                throw failure;
            }
            subscription.subscribed();
        };
    }

    @Override
    public void request(long demand) {
        synchronized (this) {
            if (state == State.CANCELLED || state == State.TERMINATED || state == State.INVALID_DEMAND) {
                return;
            }
            state = demand <= 0 ? State.INVALID_DEMAND : State.REQUESTED;
            startIfReady();
        }
        if (demand <= 0) {
            loads.cancel();
        }
    }

    @Override
    public void cancel() {
        synchronized (this) {
            if (state == State.TERMINATED) {
                return;
            }
            state = State.CANCELLED;
        }
        loads.cancel();
    }

    private synchronized void subscribed() {
        subscribed = true;
        startIfReady();
    }

    private void startIfReady() {
        if (subscribed && !started && (state == State.REQUESTED || state == State.INVALID_DEMAND)) {
            started = true;
            Thread.startVirtualThread(this::run);
        }
    }

    private synchronized boolean canEmit() {
        return state == State.REQUESTED;
    }

    // The computation boundary must signal thrown errors to the subscriber as well as exceptions.
    @SuppressWarnings("java:S1181")
    private void run() {
        if (!canEmit()) {
            finish(null);
            return;
        }
        T value;
        try {
            value = Objects.requireNonNull(compute.apply(loads));
        } catch (Throwable failure) {
            finish(failure instanceof PublisherLoad.LoadFailure ? failure.getCause() : failure);
            return;
        }

        if (canEmit()) {
            try {
                downstream.onNext(value);
            } catch (Exception failure) {
                cancel();
                throw failure;
            }
        }
        finish(null);
    }

    private void finish(@Nullable Throwable failure) {
        synchronized (this) {
            if (state == State.CANCELLED || state == State.TERMINATED) {
                return;
            }
            if (state == State.INVALID_DEMAND) {
                failure = new IllegalArgumentException("Demand must be positive");
            }
            state = State.TERMINATED;
        }

        if (failure == null) {
            downstream.onComplete();
        } else {
            downstream.onError(failure);
        }
    }
}
