package com.github.rahulsom.grooves;

import static com.github.rahulsom.grooves.AcceptanceTestFixture.createQuery;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.AcceptanceTestFixture.Aggregate;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Event;
import com.github.rahulsom.grooves.formal.MergeReplayState;
import java.util.ArrayList;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class MergeReplayConformanceTest {
    private static final int SOURCE = 1;
    private static final int TARGET = 2;

    @Test
    void matchesCompletedTlcQueries() {
        try (var states = MergeReplayState.stream()) {
            var completed = states.filter(MergeReplayState::done).distinct().toList();
            assertThat(completed).isNotEmpty();
            completed.forEach(this::assertQuery);
        }
    }

    private void assertQuery(MergeReplayState state) {
        var events = new ArrayList<Event>();
        for (int version = 1; version <= state.owners().size(); version++) {
            int owner = state.owners().get(version - 1);
            if (owner != 0) {
                events.add(new Event(version, owner, EventType.Normal, version, Integer.toString(version)));
            }
        }
        int deprecatedById = state.owners().size() + 1;
        int deprecatesId = deprecatedById + 1;
        events.add(new Event(
                deprecatedById, SOURCE, EventType.DeprecatedBy, state.mergeVersion(), TARGET + "," + deprecatesId));
        events.add(new Event(
                deprecatesId, TARGET, EventType.Deprecates, state.mergeVersion(), SOURCE + "," + deprecatedById));

        var result = createQuery(events.toArray(Event[]::new))
                .computeSnapshot(new Aggregate(SOURCE), state.queryVersion(), state.followRedirect());
        assertThat(result instanceof GroovesResult.Redirect<?, ?, ?>)
                .as("result type for %s", state)
                .isEqualTo(state.redirected());

        switch (result) {
            case GroovesResult.Redirect(var aggregate, var at) -> {
                assertThat(aggregate.getId())
                        .as("redirect aggregate for %s", state)
                        .isEqualTo(state.resultAggregate());
                assertThat(at).as("redirect version for %s", state).isEqualTo(state.resultVersion());
            }
            case GroovesResult.Success(var snapshot) -> {
                var expectedSummary =
                        state.applied().stream().map(id -> id + ",").collect(Collectors.joining());
                var expectedDeprecated = state.deprecated() ? new String[] {Integer.toString(SOURCE)} : new String[0];
                assertThat(snapshot.getAggregateId())
                        .as("snapshot aggregate for %s", state)
                        .isEqualTo(state.resultAggregate());
                assertThat(snapshot.getVersion())
                        .as("snapshot version for %s", state)
                        .isEqualTo(state.resultVersion());
                assertThat(snapshot.getSummary())
                        .as("applied events for %s", state)
                        .isEqualTo(expectedSummary);
                assertThat(snapshot.getDeprecatedAggregates())
                        .as("deprecated aggregates for %s", state)
                        .containsExactly(expectedDeprecated);
            }
        }
    }
}
