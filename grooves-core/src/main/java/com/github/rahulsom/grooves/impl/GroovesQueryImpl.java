package com.github.rahulsom.grooves.impl;

import com.github.rahulsom.grooves.DeprecatedByResult;
import com.github.rahulsom.grooves.EventApplyOutcome;
import com.github.rahulsom.grooves.EventType;
import com.github.rahulsom.grooves.GroovesQuery;
import com.github.rahulsom.grooves.GroovesResult;
import com.github.rahulsom.grooves.functions.ApplyMoreEventsPredicate;
import com.github.rahulsom.grooves.functions.DeprecatedByProvider;
import com.github.rahulsom.grooves.functions.Deprecator;
import com.github.rahulsom.grooves.functions.EmptySnapshotProvider;
import com.github.rahulsom.grooves.functions.EventClassifier;
import com.github.rahulsom.grooves.functions.EventHandler;
import com.github.rahulsom.grooves.functions.EventIdProvider;
import com.github.rahulsom.grooves.functions.EventVersioner;
import com.github.rahulsom.grooves.functions.EventsProvider;
import com.github.rahulsom.grooves.functions.ExceptionHandler;
import com.github.rahulsom.grooves.functions.RevertedEventProvider;
import com.github.rahulsom.grooves.functions.SnapshotProvider;
import com.github.rahulsom.grooves.functions.SnapshotVersioner;
import com.github.rahulsom.grooves.logging.IndentedLogging;
import com.github.rahulsom.grooves.logging.Trace;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Default implementation of the GroovesQuery interface that provides snapshot computation.
 * This implementation orchestrates functional components to build snapshots from event streams,
 * handling redirects, deprecations, reverts, and exceptions as needed.
 *
 * @param <VersionOrTimestampT> the type used for versioning (timestamp or version number)
 * @param <SnapshotT> the type of the computed snapshot
 * @param <AggregateT> the type of the aggregate being queried
 * @param <EventT> the type of events in the stream
 * @param <EventIdT> the type of event identifiers
 */
@RequiredArgsConstructor
public class GroovesQueryImpl<VersionOrTimestampT, SnapshotT, AggregateT, EventT, EventIdT>
        implements GroovesQuery<AggregateT, VersionOrTimestampT, SnapshotT> {

    private final SnapshotProvider<AggregateT, VersionOrTimestampT, SnapshotT> snapshotProvider;
    private final EmptySnapshotProvider<AggregateT, SnapshotT> emptySnapshotProvider;
    private final EventsProvider<AggregateT, VersionOrTimestampT, SnapshotT, EventT> eventsProvider;
    private final ApplyMoreEventsPredicate<SnapshotT> applyMoreEventsPredicate;
    private final EventClassifier<EventT> eventClassifier;
    private final Deprecator<SnapshotT, EventT> deprecator;
    private final ExceptionHandler<SnapshotT, EventT> exceptionHandler;
    private final EventHandler<EventT, SnapshotT> eventHandler;
    private final EventVersioner<EventT, VersionOrTimestampT> eventVersioner;
    private final SnapshotVersioner<SnapshotT, VersionOrTimestampT> snapshotVersioner;
    private final DeprecatedByProvider<EventT, AggregateT, EventIdT> deprecatedByProvider;
    private final RevertedEventProvider<EventT> revertedEventProvider;
    private final EventIdProvider<EventT, EventIdT> eventIdProvider;

    private final Logger log = LoggerFactory.getLogger(getClass());

    @Trace
    @Override
    public GroovesResult<SnapshotT, AggregateT, VersionOrTimestampT> computeSnapshot(
            AggregateT aggregate, VersionOrTimestampT at, boolean redirect) {
        final var aggregates = List.of(aggregate);
        var snapshot = snapshotProvider.invoke(aggregate, at);
        List<EventT> events = null;
        if (snapshot != null && snapshotProvider.hasMergeFreePrefix(snapshot)) {
            events = eventsProvider.invoke(aggregates, at, snapshot).toList();
            if (events.stream().anyMatch(this::isMergeMarker)) {
                snapshot = null;
                events = null;
            }
        } else if (snapshot != null && hasMergeEvents(aggregate, at)) {
            // A snapshot's version cannot distinguish a direct query from one that followed a redirect.
            snapshot = null;
        }
        final var fromCache = snapshot != null;
        if (snapshot == null) {
            snapshot = emptySnapshotProvider.invoke(aggregate);
        }
        if (events == null) {
            events = eventsProvider.invoke(aggregates, at, snapshot).toList();
        }

        return computeSnapshotImpl(
                events, snapshot, new ReplayScope<>(aggregates, Set.of()), at, redirect, fromCache, (c, s) -> {
                    if (s != null) {
                        log.trace("{} -> {}", c.data, s);
                    }
                    IndentedLogging.stepOut();
                });
    }

    private record CallIdentifier(String data) {}

    private record ReplayScope<A, I>(List<A> aggregates, Set<I> followedMarkers) {}

    private GroovesResult<SnapshotT, AggregateT, VersionOrTimestampT> computeSnapshotImpl(
            List<EventT> events,
            SnapshotT snapshot,
            ReplayScope<AggregateT, EventIdT> scope,
            VersionOrTimestampT at,
            boolean redirect,
            boolean fromCache,
            BiConsumer<CallIdentifier, @Nullable SnapshotT> beforeReturn) {
        final var indent = IndentedLogging.indent();
        final var aggregates = scope.aggregates();

        final var callIdentifier = new CallIdentifier("%scomputeSnapshotImpl(<... %d items>, %s, %s, %s)"
                .formatted(indent, events.size(), snapshot, aggregates, at));
        log.trace(callIdentifier.data);
        IndentedLogging.stepIn();

        final var revertEvents = new ArrayList<EventT>();
        final var forwardEvents = new ArrayList<EventT>();
        classifyEventsByDirection(events, revertEvents, forwardEvents);

        BiConsumer<CallIdentifier, @Nullable SnapshotT> beforeReturnWithLogger = (c, s) -> {
            beforeReturn.accept(c, s);
            IndentedLogging.stepOut();
        };
        if (revertsRequireReplay(revertEvents, indent, forwardEvents)) {
            if (!fromCache) {
                beforeReturn.accept(callIdentifier, null);
                throw new IllegalStateException("A revert targets an event outside the full replay history");
            }
            final var snapshot1 = emptySnapshotProvider.invoke(aggregates.getFirst());
            final var events1 = eventsProvider.invoke(aggregates, at, snapshot1).toList();
            return computeSnapshotImpl(events1, snapshot1, scope, at, redirect, false, beforeReturnWithLogger);
        }

        removeDeprecatedForwardEvents(snapshot, forwardEvents);

        for (EventT event : forwardEvents) {
            if (applyMoreEventsPredicate.invoke(snapshot)) {
                EventApplyOutcome outcome;
                switch (eventClassifier.invoke(event)) {
                    case Normal -> outcome = tryRunning(snapshot, event, () -> eventHandler.invoke(event, snapshot));
                    case Deprecates -> {
                        beforeReturn.accept(callIdentifier, null);
                        throw new IllegalStateException("Shouldn't have found Deprecates event here - " + event);
                    }
                    case DeprecatedBy -> {
                        final var ret = deprecatedByProvider.invoke(event);

                        if (!redirect) {
                            final var redirectVersion = eventVersioner.invoke(getRefEvent(ret));
                            beforeReturn.accept(callIdentifier, null);
                            return new GroovesResult.Redirect<>(ret.aggregate(), redirectVersion);
                        }

                        log.debug(
                                "{}  ...The aggregate was deprecated by {}. Recursing to compute snapshot for it...",
                                indent,
                                ret.aggregate());
                        // A target snapshot's version does not tell us which source events it includes.
                        final var otherSnapshot = emptySnapshotProvider.invoke(ret.aggregate());
                        final var newAggregates = new ArrayList<>(List.of(ret.aggregate()));
                        newAggregates.addAll(aggregates);
                        var replayAt = at;
                        var newEvents = eventsProvider
                                .invoke(newAggregates, replayAt, otherSnapshot)
                                .toList();
                        final var expandsCutoff = !containsEvent(newEvents, ret.eventId());
                        if (expandsCutoff) {
                            // The two markers can have different positions. Preserve replay at the
                            // counterpart's position when it is beyond the requested cutoff.
                            replayAt = eventVersioner.invoke(getRefEvent(ret));
                            newEvents = eventsProvider
                                    .invoke(newAggregates, replayAt, otherSnapshot)
                                    .toList();
                        }
                        final var outgoingId = eventIdProvider.invoke(event);
                        final var followedMarkers = new HashSet<>(scope.followedMarkers());
                        followedMarkers.add(outgoingId);
                        followedMarkers.add(ret.eventId());
                        final var revertedMarkers = revertedMergeMarkers(newEvents, followedMarkers);
                        if (!revertedMarkers.isEmpty()) {
                            if (revertedMarkers.contains(outgoingId)
                                    || revertedMarkers.contains(ret.eventId())
                                    || !expandsCutoff) {
                                continue;
                            }
                            // The expanded history invalidates an earlier hop, so reroute from the original aggregate.
                            final var original = aggregates.getLast();
                            final var originalSnapshot = emptySnapshotProvider.invoke(original);
                            final var originalScope =
                                    new ReplayScope<AggregateT, EventIdT>(List.of(original), Set.of());
                            final var originalEvents = eventsProvider
                                    .invoke(originalScope.aggregates(), replayAt, originalSnapshot)
                                    .toList();
                            return computeSnapshotImpl(
                                    originalEvents,
                                    originalSnapshot,
                                    originalScope,
                                    replayAt,
                                    true,
                                    false,
                                    beforeReturnWithLogger);
                        }
                        return computeSnapshotImpl(
                                newEvents,
                                otherSnapshot,
                                new ReplayScope<>(newAggregates, followedMarkers),
                                replayAt,
                                true,
                                false,
                                beforeReturnWithLogger);
                    }
                    case Revert -> {
                        beforeReturn.accept(callIdentifier, null);
                        throw new IllegalStateException("Shouldn't have found Revert event here - " + event);
                    }
                    default -> throw new IllegalStateException("Unknown event type: " + eventClassifier.invoke(event));
                }

                final var versionOrTimestamp = eventVersioner.invoke(event);
                snapshotVersioner.invoke(snapshot, versionOrTimestamp);

                if (outcome == EventApplyOutcome.RETURN) {
                    log.debug("{}  ...Event apply outcome was RETURN. " + "Returning snapshot...", indent);
                    beforeReturn.accept(callIdentifier, snapshot);
                    return new GroovesResult.Success<>(snapshot);
                }
            }
        }

        if (!events.isEmpty()) {
            var versionOrTimestamp = eventVersioner.invoke(events.getLast());
            snapshotVersioner.invoke(snapshot, versionOrTimestamp);
        }

        beforeReturn.accept(callIdentifier, snapshot);
        return new GroovesResult.Success<>(snapshot);
    }

    private EventT getRefEvent(DeprecatedByResult<AggregateT, EventIdT> ret) {
        return eventsProvider
                .invoke(List.of(ret.aggregate()), null, emptySnapshotProvider.invoke(ret.aggregate()))
                .toList()
                .stream()
                .filter(e -> Objects.equals(eventIdProvider.invoke(e), ret.eventId()))
                .findFirst()
                .orElseThrow();
    }

    private boolean hasMergeEvents(AggregateT aggregate, VersionOrTimestampT at) {
        return eventsProvider.hasMergeEvents(aggregate, at).orElseGet(() -> {
            try (var history = eventsProvider.invoke(List.of(aggregate), at, emptySnapshotProvider.invoke(aggregate))) {
                return history.anyMatch(this::isMergeMarker);
            }
        });
    }

    private boolean isMergeMarker(EventT event) {
        var type = eventClassifier.invoke(event);
        return type == EventType.Deprecates || type == EventType.DeprecatedBy;
    }

    private Set<EventIdT> revertedMergeMarkers(List<EventT> events, Set<EventIdT> markerIds) {
        final var reverts = new ArrayList<EventT>();
        final var active = new ArrayList<EventT>();
        classifyEventsByDirection(events, reverts, active);
        if (reverts.isEmpty() || revertsRequireReplay(reverts, IndentedLogging.indent(), active)) {
            return Set.of();
        }
        return markerIds.stream()
                .filter(id -> !containsEvent(active, id) && containsEvent(events, id))
                .collect(Collectors.toSet());
    }

    private boolean containsEvent(List<EventT> events, EventIdT id) {
        return events.stream().anyMatch(event -> Objects.equals(eventIdProvider.invoke(event), id));
    }

    private void removeDeprecatedForwardEvents(SnapshotT snapshot, List<EventT> forwardEvents) {
        final var deprecatesEvents = forwardEvents.stream()
                .filter(event -> eventClassifier.invoke(event) == EventType.Deprecates)
                .collect(Collectors.toCollection(ArrayList::new));
        while (!deprecatesEvents.isEmpty()) {
            final var event = deprecatesEvents.removeFirst();
            final var converseId = deprecatedByProvider.invoke(event).eventId();
            deprecator.invoke(snapshot, event);
            forwardEvents.remove(event);
            forwardEvents.removeIf(e -> Objects.equals(eventIdProvider.invoke(e), converseId));
        }
    }

    private void classifyEventsByDirection(List<EventT> events, List<EventT> revertEvents, List<EventT> forwardEvents) {
        for (EventT event : events) {
            if (eventClassifier.invoke(event) == EventType.Revert) {
                revertEvents.add(event);
            } else {
                forwardEvents.add(event);
            }
        }
    }

    private boolean revertsRequireReplay(List<EventT> revertEvents, String indent, List<EventT> forwardEvents) {
        var canceled = new HashSet<EventT>();
        while (!revertEvents.isEmpty()) {
            var mostRecentRevert = revertEvents.removeLast();
            var revertedEvent = revertedEventProvider.invoke(mostRecentRevert);

            if (revertedEvent == null) {
                return true;
            }

            if (revertEvents.remove(revertedEvent)) {
                canceled.add(revertedEvent);
                log.debug("{}  ...Reverting revertEvent {} based on {}", indent, revertedEvent, mostRecentRevert);
            } else if (forwardEvents.remove(revertedEvent)) {
                canceled.add(revertedEvent);
                log.debug("{}  ...Reverting forwardEvent {} based on {}", indent, revertedEvent, mostRecentRevert);
            } else if (!canceled.contains(revertedEvent)) {
                log.debug(
                        "{}  ...Reverted event {} is outside the replay suffix. Replaying from scratch.",
                        indent,
                        revertedEvent);
                return true;
            }
        }
        return false;
    }

    private EventApplyOutcome tryRunning(SnapshotT snapshot, EventT event, Supplier<EventApplyOutcome> code) {
        try {
            return code.get();
        } catch (Exception e) {
            return exceptionHandler.invoke(e, snapshot, event);
        }
    }
}
