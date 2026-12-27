package com.github.rahulsom.grooves.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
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
        var resolution = resolve(history, isRevert, target, eventId);
        return resolution.missingTarget() ? Optional.empty() : Optional.of(resolution.events());
    }

    static <EventT, EventIdT> Resolution<EventT> resolve(
            List<EventT> history,
            Predicate<EventT> isRevert,
            UnaryOperator<@Nullable EventT> target,
            Function<EventT, @Nullable EventIdT> eventId) {
        return resolve(history, isRevert, target, eventId, ignored -> false);
    }

    static <EventT, EventIdT> Resolution<EventT> resolve(
            List<EventT> history,
            Predicate<EventT> isRevert,
            UnaryOperator<@Nullable EventT> target,
            Function<EventT, @Nullable EventIdT> eventId,
            Predicate<EventT> knownOutsideHistory) {
        var reverts = new ArrayList<EventT>();
        List<EventT> forward = new ArrayList<>();
        for (var event : history) {
            (isRevert.test(event) ? reverts : forward).add(event);
        }
        var canceled = new HashSet<EventIdT>();
        var canceledByIdentity = Collections.newSetFromMap(new IdentityHashMap<EventT, Boolean>());
        boolean missing = false;
        while (!reverts.isEmpty()) {
            var reverted = target.apply(reverts.removeLast());
            if (reverted == null) {
                missing = true;
                continue;
            }
            var id = eventId.apply(reverted);
            Predicate<EventT> matchesTarget =
                    candidate -> id == null ? candidate == reverted : Objects.equals(id, eventId.apply(candidate));
            if (reverts.removeIf(matchesTarget) || forward.removeIf(matchesTarget)) {
                if (id == null) {
                    canceledByIdentity.add(reverted);
                } else {
                    canceled.add(id);
                }
            } else if ((id == null ? !canceledByIdentity.contains(reverted) : !canceled.contains(id))
                    && !knownOutsideHistory.test(reverted)) {
                missing = true;
            }
        }
        return new Resolution<>(forward, missing);
    }

    record Resolution<EventT>(List<EventT> events, boolean missingTarget) {}
}
