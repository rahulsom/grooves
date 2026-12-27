package com.github.rahulsom.grooves;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.AcceptanceTestFixture.Aggregate;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Event;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Snapshot;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Storable;
import com.github.rahulsom.grooves.formal.SnapshotReuseState;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class SnapshotReuseConformanceTest {
    private static final int SOURCE = 1;
    private static final int TARGET = 2;

    @Test
    void matchesTlcWhenReusingTheResultOfAnEarlierQuery() {
        try (var quiet = MDC.putCloseable("bulkReplay", "true");
                var states = SnapshotReuseState.stream()) {
            var cases = states.filter(SnapshotReuseState::done).distinct().toList();
            assertThat(cases)
                    .anyMatch(state -> state.cacheFrom() == SOURCE
                            && state.cacheAt() == 3
                            && state.acquiredAt() == 4
                            && state.queried() == TARGET
                            && state.at() == 4)
                    .anyMatch(state -> state.undoNormal()
                            && state.cacheFrom() == TARGET
                            && state.cacheAt() == 2
                            && state.queried() == TARGET
                            && state.at() == 5)
                    .anyMatch(state -> state.stop() == 3
                            && state.cacheFrom() == TARGET
                            && state.cacheAt() == 1
                            && state.queried() == TARGET
                            && state.at() == 2
                            && state.applied().equals(List.of(2, 3)))
                    .anyMatch(state -> state.redirected() && state.cacheFrom() == SOURCE);
            cases.forEach(SnapshotReuseConformanceTest::assertQueries);
        }
    }

    private static void assertQueries(SnapshotReuseState state) {
        var records = history(state);
        var cold = query(records, state.stop());
        var produced = cold.computeSnapshot(new Aggregate(state.cacheFrom()), state.cacheAt());
        var cached = new Snapshot(
                produced.getAggregateId(),
                produced.getVersion(),
                produced.getSummary(),
                new ArrayList<>(produced.getDeprecatedAggregates()));
        records.add(cached);
        var warm = query(records, state.stop());

        var aggregate = new Aggregate(state.queried());
        var expected = cold.computeSnapshot(aggregate, state.at(), state.follow());
        var actual = warm.computeSnapshot(aggregate, state.at(), state.follow());
        assertThat(resultDetails(actual)).as("cache equivalence for %s", state).isEqualTo(resultDetails(expected));

        var summary = state.applied().stream().map(id -> id + ",").collect(Collectors.joining());
        List<String> deprecated = state.deprecated() ? List.of(Integer.toString(SOURCE)) : List.of();
        assertThat(resultDetails(actual))
                .as("TLC result for %s", state)
                .isEqualTo(new ResultDetails(state.result(), state.cursor(), summary, deprecated, state.redirected()));
    }

    private static List<Storable> history(SnapshotReuseState state) {
        var records = new ArrayList<Storable>();
        records.add(normal(1, SOURCE, 1));
        records.add(normal(2, TARGET, 1));
        records.add(normal(3, TARGET, 2));
        records.add(normal(4, TARGET, 2));
        records.add(new Event(5, SOURCE, EventType.DeprecatedBy, 3, TARGET + ",6"));
        records.add(new Event(6, TARGET, EventType.Deprecates, state.acquiredAt(), SOURCE + ",5"));
        records.add(normal(7, TARGET, 4));
        if (state.undoMerge()) {
            records.add(new Event(8, SOURCE, EventType.Revert, 5, "5"));
            records.add(new Event(9, TARGET, EventType.Revert, 5, "6"));
        }
        records.add(normal(10, TARGET, 6));
        if (state.undoNormal()) {
            records.add(new Event(11, TARGET, EventType.Revert, 5, "3"));
        }
        return records;
    }

    private static Event normal(int id, int owner, int at) {
        return new Event(id, owner, EventType.Normal, at, Integer.toString(id));
    }

    private static GroovesQuery<Aggregate, Integer, Snapshot> query(List<Storable> records, int stop) {
        return AcceptanceTestFixture.queryBuilder(ignored -> {}, records.toArray(Storable[]::new))
                .eventHandler((event, snapshot) -> {
                    snapshot.setSummary(snapshot.getSummary() + event.getData() + ",");
                    return event.getId() == stop ? EventApplyOutcome.RETURN : EventApplyOutcome.CONTINUE;
                })
                .build()
                .toQuery();
    }

    private record ResultDetails(
            int aggregate, int cursor, String summary, List<String> deprecated, boolean redirected) {}

    private static ResultDetails resultDetails(GroovesResult<Snapshot, Aggregate, Integer> result) {
        return switch (result) {
            case GroovesResult.Success(var snapshot) ->
                new ResultDetails(
                        snapshot.getAggregateId(),
                        snapshot.getVersion(),
                        snapshot.getSummary(),
                        snapshot.getDeprecatedAggregates(),
                        false);
            case GroovesResult.Redirect(var aggregate, var cursor) ->
                new ResultDetails(aggregate.getId(), cursor, "", List.of(), true);
        };
    }
}
