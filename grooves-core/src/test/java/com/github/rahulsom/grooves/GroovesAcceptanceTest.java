package com.github.rahulsom.grooves;

import static com.github.rahulsom.grooves.AcceptanceTestFixture.Aggregate;
import static com.github.rahulsom.grooves.AcceptanceTestFixture.Event;
import static com.github.rahulsom.grooves.AcceptanceTestFixture.Snapshot;
import static com.github.rahulsom.grooves.AcceptanceTestFixture.createQuery;
import static com.github.rahulsom.grooves.AcceptanceTestFixture.mergeFreeSnapshot;
import static com.github.rahulsom.grooves.AcceptanceTestFixture.queryBuilder;
import static com.github.rahulsom.grooves.EventType.DeprecatedBy;
import static com.github.rahulsom.grooves.EventType.Deprecates;
import static com.github.rahulsom.grooves.EventType.Normal;
import static com.github.rahulsom.grooves.EventType.Revert;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.rahulsom.grooves.functions.EventsProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class GroovesAcceptanceTest {
    @Test
    void shouldApplyEventsIfSnapshotProviderReturnsNull() {
        final var queryAggregate = new Aggregate(1);

        final var groovesQuery =
                createQuery(new Event(1, 1, Normal, 1, "Line 1"), new Event(2, 1, Normal, 2, "Line 2"));

        final var snapshot1 = groovesQuery.computeSnapshot(queryAggregate, 1);
        assertThat(snapshot1.getSummary()).isEqualTo("Line 1,");
        assertThat(snapshot1.getVersion()).isEqualTo(1);

        final var snapshot2 = groovesQuery.computeSnapshot(queryAggregate, 2);
        assertThat(snapshot2.getSummary()).isEqualTo("Line 1,Line 2,");
        assertThat(snapshot2.getVersion()).isEqualTo(2);
    }

    @Test
    void shouldApplyEventsIfSnapshotProviderReturnsValue() {
        final var queryAggregate = new Aggregate(1);

        final var groovesQuery = createQuery(
                new Snapshot(1, 2, "Line 1,Line 2,", new ArrayList<>()),
                new Event(3, 1, Normal, 3, "Line 3"),
                new Event(4, 1, Normal, 4, "Line 4"));

        final var snapshot3 = groovesQuery.computeSnapshot(queryAggregate, 3);
        assertThat(snapshot3.getSummary()).isEqualTo("Line 1,Line 2,Line 3,");
        assertThat(snapshot3.getVersion()).isEqualTo(3);

        final var snapshot4 = groovesQuery.computeSnapshot(queryAggregate, 4);
        assertThat(snapshot4.getSummary()).isEqualTo("Line 1,Line 2,Line 3,Line 4,");
        assertThat(snapshot4.getVersion()).isEqualTo(4);
    }

    @Test
    void shouldReadOnlyTheSuffixWhenAnIndexedCheckFindsNoMergeEvents() {
        var cached = new Snapshot(1, 2, "Line 1,Line 2,", new ArrayList<>());
        var lookupBounds = new ArrayList<Integer>();
        var provider = new EventsProvider<Aggregate, Integer, Snapshot, Event>() {
            @Override
            public Stream<Event> invoke(List<Aggregate> aggregates, Integer at, Snapshot lastSnapshot) {
                assertThat(lastSnapshot).isSameAs(cached);
                return Stream.of(new Event(3, 1, Normal, 3, "Line 3"));
            }

            @Override
            public Optional<Boolean> hasMergeEvents(Aggregate aggregate, Integer at) {
                lookupBounds.add(at);
                return Optional.of(false);
            }
        };
        var query = queryBuilder(aggregates -> {}, cached)
                .eventsProvider(provider)
                .build()
                .toQuery();

        var snapshot = query.computeSnapshot(new Aggregate(1), 3);

        assertThat(snapshot.getSummary()).isEqualTo("Line 1,Line 2,Line 3,");
        assertThat(snapshot.getVersion()).isEqualTo(3);
        assertThat(lookupBounds).containsExactly(3);
    }

    @Test
    void shouldReadOnlyTheSuffixOfAKnownMergeFreeSnapshot() {
        var cached = new Snapshot(1, 1, "Line 1,", new ArrayList<>());
        var query = queryBuilder(aggregates -> {}, new Event(2, 1, Normal, 2, "Line 2"))
                .snapshotProvider(mergeFreeSnapshot(cached))
                .emptySnapshotProvider(aggregate -> {
                    throw new AssertionError("A known merge-free snapshot does not need a history scan");
                })
                .build()
                .toQuery();

        assertThat(query.computeSnapshot(new Aggregate(1), 2).getSummary()).isEqualTo("Line 1,Line 2,");
    }

    @Test
    void shouldRebuildAKnownMergeFreeSnapshotWhenTheSuffixContainsAMerge() {
        var cached = new Snapshot(1, 1, "Line 1,", new ArrayList<>());
        var query = queryBuilder(
                        aggregates -> {},
                        new Event(1, 1, Normal, 1, "Line 1"),
                        new Event(2, 1, DeprecatedBy, 2, "2,3"),
                        new Event(3, 2, Deprecates, 2, "1,2"),
                        new Event(4, 2, Normal, 3, "Line 4"))
                .snapshotProvider(mergeFreeSnapshot(cached))
                .build()
                .toQuery();

        var snapshot = query.computeSnapshot(new Aggregate(1), 3);
        assertThat(snapshot.getAggregateId()).isEqualTo(2);
        assertThat(snapshot.getSummary()).isEqualTo("Line 1,Line 4,");
        assertThat(snapshot.getDeprecatedAggregates()).containsExactly("1");
    }

    @Test
    void shouldRevertEventIfNotApplied() {
        final var queryAggregate = new Aggregate(1);

        final var groovesQuery = createQuery(
                new Event(1, 1, Normal, 1, "Line 1"),
                new Event(2, 1, Normal, 2, "Line 2"),
                new Event(3, 1, Revert, 3, "1"));

        final var snapshot1 = groovesQuery.computeSnapshot(queryAggregate, 1);
        assertThat(snapshot1.getSummary()).isEqualTo("Line 1,");
        assertThat(snapshot1.getVersion()).isEqualTo(1);

        final var snapshot2 = groovesQuery.computeSnapshot(queryAggregate, 2);
        assertThat(snapshot2.getSummary()).isEqualTo("Line 1,Line 2,");
        assertThat(snapshot2.getVersion()).isEqualTo(2);

        final var snapshot3 = groovesQuery.computeSnapshot(queryAggregate, 3);
        assertThat(snapshot3.getSummary()).isEqualTo("Line 2,");
        assertThat(snapshot3.getVersion()).isEqualTo(3);
    }

    @Test
    void shouldRevertRevertsEventIfNotApplied() {
        final var groovesQuery = createQuery(
                new Event(1, 1, Normal, 1, "Line 1"),
                new Event(2, 1, Normal, 2, "Line 2"),
                new Event(3, 1, Revert, 3, "1"),
                new Event(4, 1, Normal, 4, "Line 4"),
                new Event(5, 1, Revert, 5, "3"));

        final var snapshot = groovesQuery.computeSnapshot(new Aggregate(1), 5);
        assertThat(snapshot.getSummary()).isEqualTo("Line 1,Line 2,Line 4,");
        assertThat(snapshot.getVersion()).isEqualTo(5);
    }

    @Test
    void shouldRevertEventIfApplied() {
        final var groovesQuery = createQuery(
                new Event(1, 1, Normal, 1, "Line 1"),
                new Event(2, 1, Normal, 2, "Line 2"),
                new Snapshot(1, 2, "Line 1,Line 2,", new ArrayList<>()),
                new Event(3, 1, Revert, 3, "1"));

        final var snapshot = groovesQuery.computeSnapshot(new Aggregate(1), 3);
        assertThat(snapshot.getSummary()).isEqualTo("Line 2,");
        assertThat(snapshot.getVersion()).isEqualTo(3);
    }

    @Test
    void shouldRejectARevertOutsideTheFullHistory() {
        var query = createQuery(new Event(1, 1, Revert, 1, "2"));

        assertThatThrownBy(() -> query.computeSnapshot(new Aggregate(1), 1))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("A revert targets an event outside the full replay history");
    }

    @Test
    void shouldMergeAggregatesAndReturnRedirect() {
        final var groovesQuery = createQuery(
                new Event(1, 1, Normal, 1, "1.1"),
                new Event(2, 2, Normal, 1, "2.1"),
                new Event(3, 1, Normal, 2, "1.2"),
                new Event(4, 2, Normal, 2, "2.2"),
                new Event(5, 1, Deprecates, 3, "2,6"),
                new Event(6, 2, DeprecatedBy, 3, "1,5"));

        final var result = groovesQuery.computeSnapshot(new Aggregate(2), 3, false);
        assertThat(result).isInstanceOf(GroovesResult.Redirect.class);
        final var aggregate = ((GroovesResult.Redirect<Snapshot, Aggregate, Integer>) result).aggregate();
        final var version = ((GroovesResult.Redirect<Snapshot, Aggregate, Integer>) result).at();

        assertThat(aggregate.getId()).isEqualTo(1);
        assertThat(version).isEqualTo(3);
    }

    @Test
    void shouldMergeAggregatesAndReturnResult() {
        final var groovesQuery = createQuery(
                new Event(1, 1, Normal, 1, "1.1"),
                new Event(2, 2, Normal, 1, "2.1"),
                new Event(3, 1, Normal, 2, "1.2"),
                new Event(4, 2, Normal, 2, "2.2"),
                new Event(5, 1, Deprecates, 3, "2,6"),
                new Event(6, 2, DeprecatedBy, 3, "1,5"));

        final var snapshot = groovesQuery.computeSnapshot(new Aggregate(2), 3);
        assertThat(snapshot.getAggregateId()).isEqualTo(1);
        assertThat(snapshot.getDeprecatedAggregates()).containsExactly("2");
        assertThat(snapshot.getSummary()).isEqualTo("1.1,2.1,1.2,2.2,");
    }
}
