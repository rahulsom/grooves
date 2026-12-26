package com.github.rahulsom.grooves.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.Flow.Subscription;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/** Collects one provider response on a query's virtual thread. */
final class PublisherLoad<T> implements Flow.Subscriber<T> {
    private static final Subscription CANCELLED = new Subscription() {
        @Override
        public void request(long demand) {
            // The sentinel absorbs demand after cancellation.
        }

        @Override
        public void cancel() {
            // The sentinel already represents a cancelled subscription.
        }
    };

    private final AtomicReference<@Nullable Subscription> subscription = new AtomicReference<>();
    private final CompletableFuture<List<T>> result = new CompletableFuture<>();
    private final List<T> items = new ArrayList<>();
    private final boolean single;

    private PublisherLoad(boolean single) {
        this.single = single;
    }

    private List<T> await(Supplier<Flow.Publisher<T>> publisher) {
        boolean completed = false;
        try {
            publisher.get().subscribe(this);
            var values = result.get();
            completed = true;
            return values;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        } catch (ExecutionException e) {
            throw (LoadFailure) Objects.requireNonNull(e.getCause());
        } finally {
            if (!completed) {
                cancel();
            }
        }
    }

    private void cancel() {
        result.cancel(false);
        var upstream = subscription.getAndSet(CANCELLED);
        if (upstream != null) {
            upstream.cancel();
        }
    }

    @Override
    public void onSubscribe(Subscription upstream) {
        if (!subscription.compareAndSet(null, upstream)) {
            upstream.cancel();
            return;
        }
        // Single-value providers get enough demand to detect an invalid second value.
        upstream.request(single ? 2 : Long.MAX_VALUE);
    }

    @Override
    public void onNext(T item) {
        if (item == null) {
            onError(new NullPointerException("The provider emitted a null value"));
        } else if (single && !items.isEmpty()) {
            onError(new IllegalStateException("The provider emitted more than one value"));
        } else if (!result.isDone()) {
            items.add(item);
        }
    }

    @Override
    public void onError(Throwable failure) {
        result.completeExceptionally(new LoadFailure(failure));
    }

    @Override
    public void onComplete() {
        result.complete(items);
    }

    /** Tracks the current provider so downstream cancellation also stops the upstream subscription. */
    static final class Scope {
        private final AtomicReference<@Nullable PublisherLoad<?>> active = new AtomicReference<>();
        private volatile boolean cancelled;

        <T> List<T> all(Supplier<Flow.Publisher<T>> publisher) {
            return await(publisher, false);
        }

        <T> Optional<T> optional(Supplier<Flow.Publisher<T>> publisher) {
            return await(publisher, true).stream().findFirst();
        }

        <T> T one(Supplier<Flow.Publisher<T>> publisher) {
            return optional(publisher).orElseThrow(() -> new NoSuchElementException("The provider emitted no value"));
        }

        private <T> List<T> await(Supplier<Flow.Publisher<T>> publisher, boolean single) {
            var load = new PublisherLoad<T>(single);
            active.set(load);
            try {
                if (cancelled) {
                    throw new CancellationException();
                }
                return load.await(publisher);
            } finally {
                active.set(null);
            }
        }

        void cancel() {
            cancelled = true;
            var load = active.get();
            if (load != null) {
                load.cancel();
            }
        }
    }

    static final class LoadFailure extends RuntimeException {
        LoadFailure(Throwable cause) {
            super(cause);
        }
    }
}
