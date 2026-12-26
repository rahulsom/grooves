package com.github.rahulsom.grooves.rx;

import java.util.concurrent.Flow;

/**
 * Finds a snapshot for a given aggregate that is at most as recent as the given version.
 *
 * @param <AggregateT> the type of aggregate
 * @param <VersionOrTimestampT> the type of version or timestamp
 * @param <SnapshotT> the type of snapshot returned
 */
@FunctionalInterface
public interface ReactiveSnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> {
    /**
     * Finds a snapshot for the aggregate that is at most as recent as the version.
     * The publisher emits at most one snapshot and completes empty when none exists.
     *
     * @param aggregate the aggregate to find a snapshot for
     * @param versionOrTimestamp the maximum version or timestamp to search up to
     * @return a publisher of the most recent snapshot at or before the specified version
     */
    Flow.Publisher<SnapshotT> invoke(AggregateT aggregate, VersionOrTimestampT versionOrTimestamp);

    /**
     * Reports whether a snapshot contains only its own aggregate's history and that history
     * has no merge markers through the snapshot version, including reverted markers.
     * Providers that persist this information can opt in to checking only the event suffix.
     *
     * @param snapshot a previously stored snapshot
     * @return true when the provider can establish both conditions
     */
    default boolean hasMergeFreePrefix(SnapshotT snapshot) {
        return false;
    }
}
