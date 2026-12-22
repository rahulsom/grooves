package com.github.rahulsom.grooves;

import static com.github.rahulsom.grooves.AcceptanceTestFixture.createQuery;
import static com.github.rahulsom.grooves.AcceptanceTestFixture.mergeFreeSnapshot;
import static com.github.rahulsom.grooves.AcceptanceTestFixture.queryBuilder;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.AcceptanceTestFixture.Aggregate;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Event;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Snapshot;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Storable;
import com.github.rahulsom.grooves.formal.MergeReplayState;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class MergeReplayConformanceTest {
    private static final int SOURCE = 1;
    private static final int TARGET = 2;

    @Test
    void matchesCompletedTlcQueries() {
        try (var quiet = MDC.putCloseable("bulkReplay", "true");
                var states = MergeReplayState.stream()) {
            var completed = states.filter(MergeReplayState::done).distinct().toList();
            assertThat(completed)
                    .anyMatch(state ->
                            state.sourceCacheThrough() > 0 && state.sourceCacheThrough() == state.queryVersion())
                    .anyMatch(state -> state.sourceCacheThrough() > 0 && state.queryVersion() >= state.mergeVersion());
            var followed = completed.stream()
                    .filter(state -> state.followRedirect() && state.queryVersion() >= state.mergeVersion())
                    .toList();
            assertThat(followed)
                    .anyMatch(state -> state.cacheThrough() == 0)
                    .anyMatch(state -> state.cacheThrough() > 0 && state.cacheThrough() < state.mergeVersion())
                    .anyMatch(state -> state.cacheThrough() == state.mergeVersion());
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

        var query = createQuery(events.toArray(Event[]::new));
        var result = query.computeSnapshot(new Aggregate(SOURCE), state.queryVersion(), state.followRedirect());
        if (state.sourceCacheThrough() > 0) {
            var cache = query.computeSnapshot(new Aggregate(SOURCE), state.sourceCacheThrough());
            var cachedQuery = queryBuilder(aggregates -> {}, events.toArray(Event[]::new))
                    .snapshotProvider(mergeFreeSnapshot(cache))
                    .build()
                    .toQuery();
            var actual =
                    cachedQuery.computeSnapshot(new Aggregate(SOURCE), state.queryVersion(), state.followRedirect());
            assertThat(actual)
                    .as("source cache equivalence for %s", state)
                    .usingRecursiveComparison()
                    .isEqualTo(result);
        }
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

                if (state.cacheThrough() > 0) {
                    var targetCache = query.computeSnapshot(new Aggregate(TARGET), state.cacheThrough());
                    assertCacheEquivalent(state, events, targetCache, snapshot);
                    if (state.cacheThrough() == state.mergeVersion()) {
                        var mergedCache = query.computeSnapshot(new Aggregate(SOURCE), state.cacheThrough());
                        assertCacheEquivalent(state, events, mergedCache, snapshot);
                    }
                }
            }
        }
    }

    private void assertCacheEquivalent(MergeReplayState state, List<Event> events, Snapshot cache, Snapshot expected) {
        var records = new ArrayList<Storable>(events);
        records.add(cache);
        var actual = createQuery(records.toArray(Storable[]::new))
                .computeSnapshot(new Aggregate(SOURCE), state.queryVersion());
        assertThat(actual)
                .as("replay with %s containing %s for %s", cache, cache.getSummary(), state)
                .usingRecursiveComparison()
                .isEqualTo(expected);
    }
}
