package com.github.rahulsom.grooves.queries.internal;

import static io.reactivex.rxjava3.core.Flowable.fromPublisher;
import static io.reactivex.rxjava3.core.Flowable.just;

import com.github.rahulsom.grooves.api.EventApplyOutcome;
import com.github.rahulsom.grooves.api.events.BaseEvent;
import com.github.rahulsom.grooves.api.events.DisjoinEvent;
import com.github.rahulsom.grooves.api.events.JoinEvent;
import com.github.rahulsom.grooves.api.snapshots.internal.BaseJoin;
import io.reactivex.rxjava3.core.Flowable;

/**
 * Executes a query as a Join.
 *
 * @param <AggregateT>         The Aggregate this join represents
 * @param <EventIdT>           The type for the EventT's id field
 * @param <EventT>             The base type for events that apply to AggregateT
 * @param <SnapshotIdT>        The type for the join's id field
 * @param <JoinedAggregateT>   The type for the other aggregate that AggregateT joins to
 * @param <SnapshotT>          The type of Snapshot that is computed
 * @param <JoinEventT>         The type of the Join Event
 * @param <DisjoinEventT>      The type of the disjoin event
 *
 * @author Rahul Somasunderam
 */
public class JoinExecutor<
                AggregateT,
                EventIdT,
                EventT extends BaseEvent<AggregateT, EventIdT, EventT>,
                JoinedAggregateT,
                SnapshotIdT,
                SnapshotT extends BaseJoin<AggregateT, SnapshotIdT, JoinedAggregateT, EventIdT, EventT>,
                JoinEventT extends JoinEvent<AggregateT, EventIdT, EventT, JoinedAggregateT>,
                DisjoinEventT extends DisjoinEvent<AggregateT, EventIdT, EventT, JoinedAggregateT>,
                QueryT extends BaseQuery<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT>>
        extends QueryExecutor<AggregateT, EventIdT, EventT, SnapshotIdT, SnapshotT, QueryT> {

    private final Class<JoinEventT> classJoinE;
    private final Class<DisjoinEventT> classDisjoinE;

    /**
     * Constructor for a join executor.
     *
     * @param classJoinE the class representing join events
     * @param classDisjoinE the class representing disjoin events
     */
    public JoinExecutor(Class<JoinEventT> classJoinE, Class<DisjoinEventT> classDisjoinE) {
        this.classJoinE = classJoinE;
        this.classDisjoinE = classDisjoinE;
    }

    @Override
    protected Flowable<EventApplyOutcome> callMethod(
            QueryT query, String methodName, SnapshotT snapshot, EventT event) {
        if (classJoinE.isInstance(event)) {
            return fromPublisher(classJoinE.cast(event).getJoinAggregateObservable())
                    .doOnNext(snapshot::addJoinedAggregate)
                    .map(ignored -> EventApplyOutcome.CONTINUE)
                    .lastElement()
                    .toFlowable();
        }
        if (classDisjoinE.isInstance(event)) {
            return fromPublisher(classDisjoinE.cast(event).getJoinAggregateObservable())
                    .doOnNext(snapshot::removeJoinedAggregate)
                    .map(ignored -> EventApplyOutcome.CONTINUE)
                    .lastElement()
                    .toFlowable();
        }
        return just(EventApplyOutcome.CONTINUE);
    }
}
