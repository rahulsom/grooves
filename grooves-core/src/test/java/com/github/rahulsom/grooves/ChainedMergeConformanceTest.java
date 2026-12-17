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

class ChainedMergeConformanceTest {
    private static final int A = 1;
    private static final int B = 2;
    private static final int C = 3;

    @Test
    void matchesTheObservedRedirectBoundary() {
        try (var states = ChainedMergeState.stream()) {
            var completed = states.filter(ChainedMergeState::done).distinct().toList();
            assertThat(completed).isNotEmpty();
            completed.forEach(this::assertQuery);
        }
    }

    private void assertQuery(ChainedMergeState state) {
        var events = new ArrayList<Event>();
        addMerge(events, A, B, state.firstMerge());
        addMerge(events, B, C, state.secondMerge());
        for (int version = 1; version <= Math.max(state.at(), state.secondMerge()); version++) {
            for (int aggregate : List.of(A, B, C)) {
                if ((version == state.firstMerge() && aggregate != C)
                        || (version == state.secondMerge() && aggregate != A)) {
                    continue;
                }
                int id = eventId(aggregate, version);
                events.add(new Event(id, aggregate, EventType.Normal, version, Integer.toString(id)));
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

    private void addMerge(List<Event> events, int source, int target, int version) {
        int deprecatedById = eventId(source, version);
        int deprecatesId = eventId(target, version);
        events.add(new Event(deprecatedById, source, EventType.DeprecatedBy, version, target + "," + deprecatesId));
        events.add(new Event(deprecatesId, target, EventType.Deprecates, version, source + "," + deprecatedById));
    }

    private int eventId(int aggregate, int version) {
        return 3 * (version - 1) + aggregate;
    }
}
