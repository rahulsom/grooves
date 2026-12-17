package com.github.rahulsom.grooves;

import static com.github.rahulsom.grooves.AcceptanceTestFixture.createQuery;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.AcceptanceTestFixture.Aggregate;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Event;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Storable;
import com.github.rahulsom.grooves.formal.MergeUndoState;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class MergeUndoConformanceTest {
    private static final int SOURCE = 1;
    private static final int TARGET = 2;
    private static final int MERGE_VERSION = 2;
    private static final int UNDO_VERSION = 4;

    @Test
    void matchesTlcQueriesBeforeAndAfterUndo() {
        try (var states = MergeUndoState.stream()) {
            var cases = states.distinct().toList();
            assertThat(cases).isNotEmpty();
            cases.forEach(this::assertQuery);
        }
    }

    private void assertQuery(MergeUndoState state) {
        var records = new ArrayList<Storable>();
        addNormalEvents(records, SOURCE, state.sourceVersions());
        addNormalEvents(records, TARGET, state.targetVersions());
        int deprecatedById = eventId(SOURCE, MERGE_VERSION);
        int deprecatesId = eventId(TARGET, MERGE_VERSION);
        records.add(
                new Event(deprecatedById, SOURCE, EventType.DeprecatedBy, MERGE_VERSION, TARGET + "," + deprecatesId));
        records.add(
                new Event(deprecatesId, TARGET, EventType.Deprecates, MERGE_VERSION, SOURCE + "," + deprecatedById));
        records.add(new Event(
                eventId(SOURCE, UNDO_VERSION),
                SOURCE,
                EventType.Revert,
                UNDO_VERSION,
                Integer.toString(deprecatedById)));
        records.add(new Event(
                eventId(TARGET, UNDO_VERSION), TARGET, EventType.Revert, UNDO_VERSION, Integer.toString(deprecatesId)));

        if (state.cacheFrom() != 0) {
            var cache = createQuery(records.toArray(Storable[]::new))
                    .computeSnapshot(new Aggregate(state.cacheFrom()), MERGE_VERSION);
            assertThat(cache.getAggregateId())
                    .as("cached aggregate for %s", state)
                    .isEqualTo(TARGET);
            assertThat(cache.getDeprecatedAggregates())
                    .as("cached deprecation for %s", state)
                    .containsExactly(Integer.toString(SOURCE));
            records.add(cache);
        }

        var snapshot = createQuery(records.toArray(Storable[]::new))
                .computeSnapshot(new Aggregate(state.queried()), state.at());
        var expectedSummary = state.applied().stream().map(id -> id + ",").collect(Collectors.joining());
        var expectedDeprecated = state.deprecated() ? List.of(Integer.toString(SOURCE)) : List.<String>of();

        assertThat(snapshot.getAggregateId())
                .as("snapshot aggregate for %s", state)
                .isEqualTo(state.resultAggregate());
        assertThat(snapshot.getVersion()).as("snapshot version for %s", state).isEqualTo(state.resultVersion());
        assertThat(snapshot.getSummary()).as("applied events for %s", state).isEqualTo(expectedSummary);
        assertThat(snapshot.getDeprecatedAggregates())
                .as("deprecated aggregates for %s", state)
                .containsExactlyElementsOf(expectedDeprecated);
    }

    private void addNormalEvents(List<Storable> records, int aggregate, List<Integer> versions) {
        for (int version : versions) {
            int id = eventId(aggregate, version);
            records.add(new Event(id, aggregate, EventType.Normal, version, Integer.toString(id)));
        }
    }

    private int eventId(int aggregate, int version) {
        return 2 * (version - 1) + aggregate;
    }
}
