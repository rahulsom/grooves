package com.github.rahulsom.grooves.functions;

import com.github.rahulsom.grooves.logging.Trace;
import org.jspecify.annotations.Nullable;

/**
 * Finds a snapshot for a given aggregate that is at most as recent as the given version.
 *
 * @param <AggregateT> the type of aggregate
 * @param <VersionOrTimestampT> the type of version or timestamp
 * @param <SnapshotT> the type of snapshot returned
 */
@FunctionalInterface
public interface SnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> {
    /**
     * Finds a snapshot for the aggregate that is at most as recent as the version.
     * If no snapshot exists at or before the version, this returns null.
     *
     * @param aggregate the aggregate to find a snapshot for
     * @param versionOrTimestamp the maximum version or timestamp to search up to
     * @return the most recent snapshot at or before the specified version, or null if none exists
     */
    @Trace
    @Nullable
    SnapshotT invoke(AggregateT aggregate, VersionOrTimestampT versionOrTimestamp);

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
