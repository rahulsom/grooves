package com.github.rahulsom.grooves;

import java.util.concurrent.Flow;

/**
 * Queries snapshots using asynchronous data providers. Each subscription runs an independent
 * query after receiving positive demand and emits one result followed by completion, or an error.
 * Each query runs on a virtual thread and buffers the requested event history for replay.
 * Cancelling a subscription cancels any in-flight data load.
 *
 * @param <AggregateT> the type of the aggregate being queried
 * @param <VersionOrTimestampT> the type used for versioning (timestamp or version number)
 * @param <SnapshotT> the type of the computed snapshot
 */
public interface ReactiveGroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> {

    /**
     * Computes a snapshot for the given aggregate at the specified point in time.
     *
     * @param aggregate the aggregate to compute the snapshot for
     * @param at the point in time (version or timestamp) to compute the snapshot at
     * @param redirect whether to handle redirects during computation
     * @return a publisher of the snapshot result or redirect
     */
    Flow.Publisher<GroovesResult<SnapshotT, AggregateT, VersionOrTimestampT>> computeSnapshot(
            AggregateT aggregate, VersionOrTimestampT at, boolean redirect);

    /**
     * Convenience method to compute a snapshot with redirects enabled.
     * Returns only the snapshot portion of the result, assuming success.
     *
     * @param aggregate the aggregate to compute the snapshot for
     * @param at the point in time (version or timestamp) to compute the snapshot at
     * @return a publisher of the computed snapshot
     */
    Flow.Publisher<SnapshotT> computeSnapshot(AggregateT aggregate, VersionOrTimestampT at);
}
