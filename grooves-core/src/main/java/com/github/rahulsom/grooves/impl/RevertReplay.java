package com.github.rahulsom.grooves.impl;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/** Resolves reverts from newest to oldest, including reverts of earlier reverts. */
public final class RevertReplay {
    private RevertReplay() {}

    /**
     * Resolves all reverts in an ordered history.
     *
     * @param history the events in replay order
     * @param isRevert classifies a revert event
     * @param target resolves a revert's target
     * @param eventId extracts an identifier used to match the target across history loads
     * @param <EventT> the event type
     * @param <EventIdT> the event identifier type
     * @return the forward events, or an empty optional if a target is outside the available history
     */
    public static <EventT, EventIdT> Optional<List<EventT>> forwardEvents(
            List<EventT> history,
            Predicate<EventT> isRevert,
            UnaryOperator<@Nullable EventT> target,
            Function<EventT, @Nullable EventIdT> eventId) {
        var reverts = new ArrayList<EventT>();
        List<EventT> forward = new ArrayList<>();
        for (var event : history) {
            (isRevert.test(event) ? reverts : forward).add(event);
        }
        var canceled = new HashSet<EventIdT>();
        while (!reverts.isEmpty()) {
            var reverted = target.apply(reverts.removeLast());
            if (reverted == null) {
                return Optional.empty();
            }
            var id = eventId.apply(reverted);
            Predicate<EventT> matchesTarget =
                    candidate -> id == null ? candidate == reverted : Objects.equals(id, eventId.apply(candidate));
            if (reverts.removeIf(matchesTarget) || forward.removeIf(matchesTarget)) {
                if (id != null) {
                    canceled.add(id);
                }
            } else if (id == null || !canceled.contains(id)) {
                return Optional.empty();
            }
        }
        return Optional.of(forward);
    }
}
