package com.github.rahulsom.grooves.test;

import java.util.Date;
import org.jspecify.annotations.Nullable;

/**
 * Carries the position and timestamp recorded on a snapshot. A query cutoff bounds
 * either position or timestamp.
 *
 * @param position the event position or maximum requested position
 * @param timestamp the event timestamp or maximum requested timestamp
 */
public record EventCursor(long position, @Nullable Date timestamp) {
    /**
     * Creates a version cutoff.
     *
     * @param position the inclusive maximum position
     * @return the cutoff
     */
    public static EventCursor atVersion(long position) {
        return new EventCursor(position, null);
    }

    /**
     * Creates a timestamp cutoff.
     *
     * @param timestamp the inclusive maximum timestamp
     * @return the cutoff
     */
    public static EventCursor atDate(Date timestamp) {
        return new EventCursor(Long.MAX_VALUE, timestamp);
    }
}
