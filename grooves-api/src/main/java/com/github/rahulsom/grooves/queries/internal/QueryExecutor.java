package com.github.rahulsom.grooves.queries.internal;

import static com.github.rahulsom.grooves.api.EventApplyOutcome.RETURN;
import static io.reactivex.rxjava3.core.Flowable.fromIterable;
import static io.reactivex.rxjava3.core.Flowable.fromPublisher;
import static io.reactivex.rxjava3.core.Flowable.just;

import com.github.rahulsom.grooves.api.EventApplyOutcome;
import com.github.rahulsom.grooves.api.GroovesException;
import com.github.rahulsom.grooves.api.events.BaseEvent;
import com.github.rahulsom.grooves.api.events.Deprecates;
import com.github.rahulsom.grooves.api.events.RevertEvent;
import com.github.rahulsom.grooves.api.snapshots.internal.BaseSnapshot;
import com.github.rahulsom.grooves.impl.RevertReplay;
import io.reactivex.rxjava3.core.Flowable;
import java.util.List;
import java.util.Objects;
import org.reactivestreams.Publisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Executes a query. This makes a query more flexible by allowing the use of different query
 * executors.
 *
 * @param <AggregateT>  The aggregate over which the query executes
 * @param <EventIdT>    The type of the EventT's id field
 * @param <EventT>      The type of the Event
 * @param <SnapshotIdT> The type of the SnapshotT's id field
 * @param <SnapshotT>   The type of the Snapshot
 * @param <QueryT>      A reference to the query type.
 * @author Rahul Somasunderam
 */
public class QueryExecutor<
                AggregateT,
                EventIdT,
                EventT extends BaseEvent<AggregateT, EventIdT, EventT>,
                SnapshotIdT,
                SnapshotT extends BaseSnapshot<AggregateT, SnapshotIdT, EventIdT, EventT>,
                QueryT extends BaseQuery<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT>>
        implements Executor<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT> {

    /**
     * The logger for this class.
     */
    @SuppressWarnings("WeakerAccess")
    protected final Logger log = LoggerFactory.getLogger(getClass());

    @Override
    public Flowable<EventT> applyReverts(Flowable<EventT> events) {
        return events.toList().flatMapPublisher(history -> {
            var forward = RevertReplay.forwardEvents(
                    history,
                    RevertEvent.class::isInstance,
                    revert -> CoreQueryAdapter.findRevertedEvent(Objects.requireNonNull(revert), history),
                    BaseEvent::getId);
            if (forward.isEmpty()) {
                throw new GroovesException("Cannot revert event that does not exist in unapplied list");
            }
            return fromIterable(forward.get());
        });
    }

    @Override
    public Flowable<SnapshotT> applyEvents(
            BaseQuery<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT> query,
            SnapshotT initialSnapshot,
            Flowable<EventT> events,
            List<Deprecates<AggregateT, EventIdT, EventT>> deprecatesList,
            AggregateT aggregate) {
        return events.toList()
                .flatMapPublisher(history -> CoreQueryAdapter.replay(
                                query,
                                this,
                                aggregate,
                                initialSnapshot,
                                history,
                                () -> just(new Pair<>(query.createEmptySnapshot(), history)))
                        .map(Pair::first));
    }

    Flowable<EventApplyOutcome> applyEvent(
            BaseQuery<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT> query, SnapshotT snapshot, EventT event) {
        return callMethod((QueryT) query, "apply" + event.getClass().getSimpleName(), snapshot, event);
    }

    /**
     * Calls a method on a Query Util instance.
     *
     * @param query      The Query Util instance
     * @param methodName The method to be called
     * @param snapshot   The snapshot to be passed to the method
     * @param event      The event to be passed to the method
     * @return An observable returned by the method, or the result of calling onException on the
     *         Util instance, or an Observable that asks to RETURN if that fails.
     */
    @SuppressWarnings("WeakerAccess")
    protected Flowable<EventApplyOutcome> callMethod(
            QueryT query, String methodName, final SnapshotT snapshot, final EventT event) {
        try {
            final var method = query.getClass().getMethod(methodName, event.getClass(), snapshot.getClass());
            return fromPublisher((Publisher<EventApplyOutcome>) method.invoke(query, event, snapshot));
        } catch (Exception e1) {
            return handleException(query, methodName, snapshot, event, e1);
        }
    }

    private Flowable<EventApplyOutcome> handleException(
            QueryT query, String methodName, SnapshotT snapshot, EventT event, Exception e1) {
        try {
            return fromPublisher(query.onException(e1, snapshot, event));
        } catch (Exception e2) {
            final var description = String.format(
                    "{Snapshot: %s; Event: %s; method: %s; originalException: %s}", snapshot, event, methodName, e1);
            log.error("Exception thrown while calling exception handler. {}", description, e2);
            return just(RETURN);
        }
    }
}
