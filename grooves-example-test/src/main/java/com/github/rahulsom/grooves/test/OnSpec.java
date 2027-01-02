package com.github.rahulsom.grooves.test;

import java.util.Date;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Helps configure the {@code on} method.
 *
 * @param <AggregateT>  The aggregate over which the query executes
 * @param <EventT>      The type of the Event
 *
 * @author Rahul Somasunderam
 */
@NoArgsConstructor
@Setter
public class OnSpec<AggregateT, EventT extends ExampleEvent<AggregateT>> {
    @Getter
    private @Nullable AggregateT aggregate;

    private @Nullable Consumer entityConsumer;
    private @Nullable Supplier<Date> timestampSupplier;
    private @Nullable Supplier<Long> positionSupplier;

    private static final Logger log = LoggerFactory.getLogger(OnSpec.class);

    /**
     * Applies an event to an aggregate. This involves checking if any important fields are
     * missing and populating them based on the suppliers.
     *
     * @param <T> type of event
     * @param event The event to be applied
     *
     * @return The event after persisting
     */
    public <T extends EventT> T apply(T event) {
        event.initialize(
                Objects.requireNonNull(aggregate),
                Objects.requireNonNull(positionSupplier),
                Objects.requireNonNull(timestampSupplier));

        Objects.requireNonNull(entityConsumer).accept(event);

        return event;
    }

    /**
     * Computes and persists a snapshot for this aggregate.
     *
     * @param <SnapshotT> the type of snapshot
     * @param compute the function that computes the snapshot
     * @return the persisted snapshot
     */
    public <SnapshotT> SnapshotT snapshotWith(Function<AggregateT, SnapshotT> compute) {
        var snapshot = compute.apply(Objects.requireNonNull(aggregate));
        Objects.requireNonNull(entityConsumer).accept(snapshot);
        log.info("Persisted {}", snapshot);
        return snapshot;
    }
}
