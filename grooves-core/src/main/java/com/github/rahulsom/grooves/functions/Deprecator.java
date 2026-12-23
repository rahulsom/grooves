package com.github.rahulsom.grooves.functions;

import com.github.rahulsom.grooves.logging.Trace;

/**
 * Stores information in a snapshot about an aggregate deprecated by an event.
 *
 * @param <SnapshotT> the type of snapshot to update
 * @param <AggregateT> the type of deprecation event
 */
@FunctionalInterface
public interface Deprecator<SnapshotT, AggregateT> {
    /**
     * Stores information in the snapshot about the aggregate deprecated by the event.
     *
     * @param snapshot the snapshot to update with deprecation information
     * @param event the event that deprecates an aggregate
     */
    @Trace
    void invoke(SnapshotT snapshot, AggregateT event);
}
