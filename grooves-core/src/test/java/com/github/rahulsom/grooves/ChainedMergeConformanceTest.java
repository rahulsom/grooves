package com.github.rahulsom.grooves;

import static com.github.rahulsom.grooves.AcceptanceTestFixture.createQuery;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.AcceptanceTestFixture.Aggregate;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Event;
import com.github.rahulsom.grooves.formal.ChainedMergeState;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class ChainedMergeConformanceTest {
    private static final int A = 1;
    private static final int B = 2;
    private static final int C = 3;

    @Test
    void matchesReplayAtTheCounterpartAndRequestedVersions() {
        try (var quiet = MDC.putCloseable("bulkReplay", "true");
                var states = ChainedMergeState.stream()) {
            var completed = states.filter(ChainedMergeState::done).distinct().toList();
            assertThat(completed)
                    .anyMatch(state -> state.followRedirect() && state.at() < state.firstMerge())
                    .anyMatch(state -> state.followRedirect()
                            && state.at() >= state.firstMerge()
                            && state.at() < state.firstCounterpart())
                    .anyMatch(state -> state.followRedirect()
                            && state.at() >= state.secondMerge()
                            && state.at() < state.secondCounterpart())
                    .anyMatch(state -> state.followRedirect()
                            && state.secondMerge() < state.secondCounterpart()
                            && state.at() == state.secondCounterpart())
                    .anyMatch(state -> state.followRedirect()
                            && state.secondMerge() < state.secondCounterpart()
                            && state.at() > state.secondCounterpart())
                    .anyMatch(state -> state.followRedirect()
                            && state.firstCounterpart() < state.firstMerge()
                            && state.secondCounterpart() < state.secondMerge()
                            && state.at() >= state.secondMerge())
                    .anyMatch(state -> state.followRedirect()
                            && state.at() == 3
                            && state.firstMerge() == 3
                            && state.firstCounterpart() == 4
                            && state.secondMerge() == 4
                            && state.secondCounterpart() == 2
                            && !state.firstReverted()
                            && !state.secondReverted()
                            && !state.firstOutgoingReverted()
                            && !state.secondOutgoingReverted()
                            && !state.earlierLinkUndone())
                    .anyMatch(state ->
                            state.earlierLinkUndone() && state.followRedirect() && state.at() == state.secondMerge())
                    .anyMatch(state -> state.followRedirect()
                            && state.firstReverted()
                            && state.at() == state.firstMerge()
                            && state.at() < state.firstCounterpart())
                    .anyMatch(state -> state.followRedirect()
                            && !state.firstReverted()
                            && state.secondReverted()
                            && state.at() == state.secondMerge()
                            && state.at() < state.secondCounterpart())
                    .anyMatch(state -> state.followRedirect()
                            && state.firstOutgoingReverted()
                            && state.at() == 2
                            && state.firstMerge() == 2
                            && state.firstCounterpart() == 4)
                    .anyMatch(state -> state.followRedirect()
                            && !state.firstReverted()
                            && !state.firstOutgoingReverted()
                            && state.secondOutgoingReverted()
                            && state.at() == state.secondMerge()
                            && state.at() < state.secondCounterpart() - 1)
                    .anyMatch(state -> !state.followRedirect()
                            && state.at() >= state.firstMerge()
                            && state.at() < state.firstCounterpart());
            completed.forEach(this::assertQuery);
        }
    }

    @Test
    void followsRedirectWhenCounterpartIsAfterTheCutoff() {
        int outgoing = eventId(A, 2);
        int counterpart = eventId(B, 3);
        var query = createQuery(
                new Event(eventId(A, 1), A, EventType.Normal, 1, "a1"),
                new Event(eventId(B, 1), B, EventType.Normal, 1, "b1"),
                new Event(outgoing, A, EventType.DeprecatedBy, 2, B + "," + counterpart),
                new Event(counterpart, B, EventType.Deprecates, 3, A + "," + outgoing),
                new Event(eventId(B, 4), B, EventType.Normal, 4, "b4"));

        var snapshot = query.computeSnapshot(new Aggregate(A), 2);
        assertThat(snapshot.getAggregateId()).isEqualTo(B);
        assertThat(snapshot.getVersion()).isEqualTo(3);
        assertThat(snapshot.getSummary()).isEqualTo("a1,b1,");
        assertThat(snapshot.getDeprecatedAggregates()).containsExactly(Integer.toString(A));
    }

    private void assertQuery(ChainedMergeState state) {
        var events = new ArrayList<Event>();
        var first = addMerge(events, A, B, state.firstMerge(), state.firstCounterpart());
        var second = addMerge(events, B, C, state.secondMerge(), state.secondCounterpart());
        if (state.firstReverted()) {
            addRevert(events, B, state.firstCounterpart(), first.counterpart());
        }
        if (state.secondReverted()) {
            addRevert(events, C, state.secondCounterpart(), second.counterpart());
        }
        if (state.firstOutgoingReverted()) {
            addRevert(events, A, state.firstCounterpart() - 1, first.outgoing());
        }
        if (state.secondOutgoingReverted()) {
            addRevert(events, B, state.secondCounterpart() - 1, second.outgoing());
        }
        if (state.earlierLinkUndone()) {
            int undoAt = state.secondCounterpart() - 1;
            addRevert(events, A, undoAt, first.outgoing());
            addRevert(events, B, undoAt, first.counterpart());
        }
        var markerSlots = events.stream()
                .map(marker -> eventId(marker.getAggregateId(), marker.getVersion()))
                .collect(Collectors.toSet());
        int lastMarker = Math.max(state.secondMerge(), state.secondCounterpart());
        for (int version = 1; version <= Math.max(state.at(), lastMarker) + 1; version++) {
            for (int aggregate : List.of(A, B, C)) {
                int id = eventId(aggregate, version);
                if (!markerSlots.contains(id)) {
                    events.add(new Event(id, aggregate, EventType.Normal, version, Integer.toString(id)));
                }
            }
        }

        var result = createQuery(events.toArray(Event[]::new))
                .computeSnapshot(new Aggregate(A), state.at(), state.followRedirect());
        assertThat(result instanceof GroovesResult.Redirect<?, ?, ?>)
                .as("result type for %s", state)
                .isEqualTo(state.redirected());

        switch (result) {
            case GroovesResult.Redirect(var aggregate, var at) -> {
                assertThat(aggregate.getId())
                        .as("redirect destination for %s", state)
                        .isEqualTo(state.resultAggregate());
                assertThat(at).as("redirect version for %s", state).isEqualTo(state.resultVersion());
            }
            case GroovesResult.Success(var snapshot) -> {
                var summary = state.applied().stream().map(id -> id + ",").collect(Collectors.joining());
                var deprecated =
                        state.deprecated().stream().map(Object::toString).toList();
                assertThat(snapshot.getAggregateId())
                        .as("snapshot aggregate for %s", state)
                        .isEqualTo(state.resultAggregate());
                assertThat(snapshot.getVersion())
                        .as("snapshot version for %s", state)
                        .isEqualTo(state.resultVersion());
                assertThat(snapshot.getSummary())
                        .as("applied events for %s", state)
                        .isEqualTo(summary);
                assertThat(snapshot.getDeprecatedAggregates())
                        .as("deprecated aggregates for %s", state)
                        .containsExactlyElementsOf(deprecated);
            }
        }
    }

    private record MergeMarkers(int outgoing, int counterpart) {}

    private MergeMarkers addMerge(
            List<Event> events, int source, int target, int sourceVersion, int counterpartVersion) {
        int deprecatedById = -events.size() - 1;
        int deprecatesId = deprecatedById - 1;
        events.add(
                new Event(deprecatedById, source, EventType.DeprecatedBy, sourceVersion, target + "," + deprecatesId));
        events.add(new Event(
                deprecatesId, target, EventType.Deprecates, counterpartVersion, source + "," + deprecatedById));
        return new MergeMarkers(deprecatedById, deprecatesId);
    }

    private void addRevert(List<Event> events, int owner, int version, int target) {
        events.add(new Event(-events.size() - 1, owner, EventType.Revert, version, Integer.toString(target)));
    }

    private int eventId(int aggregate, int version) {
        return 3 * (version - 1) + aggregate;
    }
}
