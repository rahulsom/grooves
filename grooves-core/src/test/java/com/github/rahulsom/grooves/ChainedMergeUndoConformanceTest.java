package com.github.rahulsom.grooves;

import static com.github.rahulsom.grooves.AcceptanceTestFixture.createQueryWithReadObserver;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.AcceptanceTestFixture.Aggregate;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Event;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Snapshot;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Storable;
import com.github.rahulsom.grooves.formal.ChainedMergeUndoState;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class ChainedMergeUndoConformanceTest {
    private static final int A = 1;
    private static final int B = 2;
    private static final int C = 3;

    @Test
    void matchesTlcQueriesDuringUndoAndAfterRestoringSecondLink() {
        try (var quiet = MDC.putCloseable("bulkReplay", "true");
                var states = ChainedMergeUndoState.stream()) {
            var cases = states.filter(ChainedMergeUndoState::done).distinct().toList();
            assertThat(cases)
                    .anyMatch(state -> state.queried() == A)
                    .anyMatch(state -> state.queried() == B && state.cacheFrom() == A)
                    .anyMatch(state -> state.queried() == B && state.cacheFrom() == B)
                    .anyMatch(state -> state.queried() == C && state.cacheFrom() == 0)
                    .anyMatch(state -> state.queried() == C && state.cacheFrom() == B)
                    .anyMatch(state -> state.queried() == C && state.cacheFrom() == C)
                    .anyMatch(state -> state.queried() == B
                            && state.cacheFrom() == A
                            && state.aLeavesAt() != state.bAcquiresAt()
                            && state.bLeavesAt() != state.cAcquiresAt()
                            && state.bUndoAt() < state.cUndoAt()
                            && state.at() == state.cUndoAt())
                    .anyMatch(state -> state.queried() == C
                            && state.cacheFrom() == B
                            && state.aLeavesAt() != state.bAcquiresAt()
                            && state.bLeavesAt() != state.cAcquiresAt()
                            && state.cUndoAt() < state.bUndoAt()
                            && state.at() > state.bUndoAt())
                    .anyMatch(state -> state.queried() == A
                            && state.followRedirect()
                            && state.bUndoAt() <= state.at()
                            && state.at() < state.cUndoAt())
                    .anyMatch(state -> state.queried() == C
                            && state.cacheFrom() == B
                            && state.bUndoAt() <= state.at()
                            && state.at() < state.cUndoAt())
                    .anyMatch(state -> state.queried() == B
                            && state.redirected()
                            && state.cUndoAt() <= state.at()
                            && state.at() < state.bUndoAt())
                    .anyMatch(state -> state.queried() == A
                            && state.followRedirect()
                            && state.cUndoAt() <= state.at()
                            && state.at() < state.bUndoAt())
                    .anyMatch(state -> state.queried() == B
                            && state.followRedirect()
                            && state.cacheFrom() == A
                            && state.cUndoAt() <= state.at()
                            && state.at() < state.bUndoAt())
                    .anyMatch(state -> state.queried() == A
                            && state.cRestoreAt() > 0
                            && state.at() == Math.max(state.bRestoreAt(), state.cRestoreAt()))
                    .anyMatch(state -> state.queried() == A
                            && state.followRedirect()
                            && state.bRestoreAt() > 0
                            && state.at() == state.bRestoreAt()
                            && state.at() < state.cRestoreAt())
                    .anyMatch(state -> state.queried() == A
                            && state.followRedirect()
                            && state.cRestoreAt() > 0
                            && state.at() == state.cRestoreAt()
                            && state.at() < state.bRestoreAt())
                    .anyMatch(state -> state.queried() == B
                            && state.cacheFrom() == A
                            && state.bRestoreAt() > 0
                            && state.cacheAt() == state.bRestoreAt()
                            && state.cacheAt() < state.cRestoreAt()
                            && state.at() >= state.cRestoreAt())
                    .anyMatch(state -> state.queried() == B
                            && state.cacheFrom() == A
                            && state.cRestoreAt() == 0
                            && state.cacheAt() == state.at()
                            && state.at() == Math.max(state.bUndoAt(), state.cUndoAt()))
                    .anyMatch(state -> state.queried() == B
                            && state.cacheFrom() == B
                            && state.cRestoreAt() > 0
                            && state.cacheAt() == state.cUndoAt()
                            && state.cUndoAt() < state.bUndoAt())
                    .anyMatch(state -> state.queried() == C
                            && state.cacheFrom() == C
                            && state.cRestoreAt() > 0
                            && state.at() > state.cRestoreAt()
                            && state.cacheAt() == Math.max(state.bUndoAt(), state.cUndoAt()))
                    .anyMatch(state -> state.queried() == C && state.cacheFrom() == B && state.bRestoreAt() > 0);
            cases.forEach(this::assertQuery);
        }
    }

    private void assertQuery(ChainedMergeUndoState state) {
        var records = new ArrayList<Storable>();
        for (int id : state.normalEvents()) {
            int owner = (id - 1) % 3 + 1;
            int version = (id - 1) / 3 + 1;
            records.add(new Event(id, owner, EventType.Normal, version, Integer.toString(id)));
        }
        addMerge(records, A, B, state.aLeavesAt(), state.bAcquiresAt());
        addMerge(records, B, C, state.bLeavesAt(), state.cAcquiresAt());
        addRevert(records, B, state.bUndoAt(), state.bLeavesAt());
        addRevert(records, C, state.cUndoAt(), state.cAcquiresAt());
        if (state.bRestoreAt() > 0) {
            addRevert(records, B, state.bRestoreAt(), state.bUndoAt());
            addRevert(records, C, state.cRestoreAt(), state.cUndoAt());
        }

        var aggregate = new Aggregate(state.queried());
        var coldQuery = guardedQuery(records);
        var query = coldQuery;
        if (state.cacheFrom() != 0) {
            var cache = coldQuery.computeSnapshot(new Aggregate(state.cacheFrom()), state.cacheAt());
            assertThat(cache.getAggregateId())
                    .as("cached aggregate for %s", state)
                    .isEqualTo(state.queried());
            records.add(cache);
            query = guardedQuery(records);
        }

        var cold = coldQuery.computeSnapshot(aggregate, state.at(), state.followRedirect());
        var actual = cold;
        if (state.cacheFrom() != 0) {
            actual = query.computeSnapshot(aggregate, state.at(), state.followRedirect());
            assertThat(actual)
                    .as("cache equivalence for %s", state)
                    .usingRecursiveComparison()
                    .isEqualTo(cold);
        }

        assertThat(actual instanceof GroovesResult.Redirect<?, ?, ?>)
                .as("result type for %s", state)
                .isEqualTo(state.redirected());
        switch (actual) {
            case GroovesResult.Redirect(var destination, var version) -> {
                assertThat(destination.getId())
                        .as("redirect destination for %s", state)
                        .isEqualTo(state.resultAggregate());
                assertThat(version).as("redirect version for %s", state).isEqualTo(state.resultVersion());
            }
            case GroovesResult.Success(var snapshot) -> assertSnapshot(state, snapshot);
        }
    }

    private GroovesQuery<Aggregate, Integer, Snapshot> guardedQuery(List<Storable> records) {
        return createQueryWithReadObserver(
                aggregates -> {
                    if (aggregates.stream().map(Aggregate::getId).distinct().count() < aggregates.size()) {
                        throw new IllegalStateException("Repeated redirect to " + aggregates.getFirst());
                    }
                },
                records.toArray(Storable[]::new));
    }

    private void assertSnapshot(ChainedMergeUndoState state, Snapshot actual) {
        var expectedSummary = state.applied().stream().map(id -> id + ",").collect(Collectors.joining());
        var expectedDeprecated =
                state.deprecated().stream().map(Object::toString).toList();
        assertThat(actual.getAggregateId())
                .as("snapshot aggregate for %s", state)
                .isEqualTo(state.resultAggregate());
        assertThat(actual.getVersion()).as("snapshot version for %s", state).isEqualTo(state.resultVersion());
        assertThat(actual.getSummary()).as("applied events for %s", state).isEqualTo(expectedSummary);
        assertThat(actual.getDeprecatedAggregates())
                .as("deprecated aggregates for %s", state)
                .containsExactlyElementsOf(expectedDeprecated);
    }

    private void addMerge(List<Storable> records, int source, int target, int sourceVersion, int counterpartVersion) {
        int sourceId = eventId(source, sourceVersion);
        int targetId = eventId(target, counterpartVersion);
        records.add(new Event(sourceId, source, EventType.DeprecatedBy, sourceVersion, target + "," + targetId));
        records.add(new Event(targetId, target, EventType.Deprecates, counterpartVersion, source + "," + sourceId));
    }

    private void addRevert(List<Storable> records, int owner, int at, int targetVersion) {
        records.add(new Event(
                eventId(owner, at), owner, EventType.Revert, at, Integer.toString(eventId(owner, targetVersion))));
    }

    private int eventId(int owner, int version) {
        return 3 * (version - 1) + owner;
    }
}
