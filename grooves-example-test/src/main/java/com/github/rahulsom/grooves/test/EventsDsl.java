package com.github.rahulsom.grooves.test;

import java.util.Date;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * DSL to simplify writing code with Events.
 *
 * @param <AggregateT> The Aggregate on which this operates
 * @param <EventT>     The type of event on which this operates
 *
 * @author Rahul Somasunderam
 */
@NoArgsConstructor
public class EventsDsl<AggregateT, EventT extends ExampleEvent<AggregateT>> {

    @Getter(AccessLevel.PROTECTED)
    private static final AtomicLong defaultPositionSupplier = new AtomicLong();

    /**
     * Allows executing a consumer with some context to set up events.
     *
     * @param aggregate         The aggregate on which the consumer must operate
     * @param entityConsumer    A Consumer that decides what happens when apply is called on an
     *                          entity
     * @param positionSupplier  A supplier which offers the default position number for an event
     *                          when it is not provided
     * @param timestampSupplier A supplier that provides the date for an event if it isn't set
     * @param closure           The block of code to execute with the aggregate
     *
     * @return The aggregate after all the code has been executed
     */
    public AggregateT on(
            AggregateT aggregate,
            Consumer entityConsumer,
            Supplier<Long> positionSupplier,
            Supplier<Date> timestampSupplier,
            Consumer<OnSpec<AggregateT, EventT>> closure) {

        OnSpec<AggregateT, EventT> spec = new OnSpec<>();
        spec.setAggregate(aggregate);
        spec.setEntityConsumer(entityConsumer);
        spec.setTimestampSupplier(timestampSupplier);
        spec.setPositionSupplier(positionSupplier);
        closure.accept(spec);
        return aggregate;
    }

    /**
     * Allows executing a consumer with some context to set up events.
     *
     * @param aggregate         The aggregate on which the consumer must operate
     * @param entityConsumer    A Consumer that decides what happens when apply is called on an
     *                          entity
     * @param positionSupplier  A supplier which offers the default position number for an event
     *                          when it is not provided
     * @param closure           The block of code to execute with the aggregate
     *
     * @return The aggregate after all the code has been executed
     */
    public AggregateT on(
            AggregateT aggregate,
            Consumer entityConsumer,
            Supplier<Long> positionSupplier,
            Consumer<OnSpec<AggregateT, EventT>> closure) {
        return on(aggregate, entityConsumer, positionSupplier, Date::new, closure);
    }

    /**
     * Allows executing a consumer with some context to set up events.
     *
     * @param aggregate         The aggregate on which the consumer must operate
     * @param entityConsumer    A Consumer that decides what happens when apply is called on an
     *                          entity
     * @param closure           The block of code to execute with the aggregate
     *
     * @return The aggregate after all the code has been executed
     */
    public AggregateT on(AggregateT aggregate, Consumer entityConsumer, Consumer<OnSpec<AggregateT, EventT>> closure) {
        return on(aggregate, entityConsumer, defaultPositionSupplier::incrementAndGet, Date::new, closure);
    }
}
