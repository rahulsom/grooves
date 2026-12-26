package com.github.rahulsom.grooves;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.rahulsom.grooves.IncrementalAggregation.Change;
import com.github.rahulsom.grooves.IncrementalAggregation.Delta;
import com.github.rahulsom.grooves.IncrementalAggregation.Recompute;
import com.github.rahulsom.grooves.IncrementalAggregation.Source;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class IncrementalAggregationTest {
    private record Event(String member, int at, int amount, boolean unsafe) {}

    private static class TestSource implements Source<String, Integer, Integer> {
        private final List<Event> events = List.of(
                new Event("a", 1, 10, false),
                new Event("b", 1, 20, false),
                new Event("c", 1, 30, false),
                new Event("a", 2, 5, false),
                new Event("b", 2, 2, false),
                new Event("b", 3, -20, true),
                new Event("c", 3, 3, false),
                new Event("a", 4, 7, false));
        private final List<String> snapshots = new ArrayList<>();
        private Set<String> requested;
        private int fetches;
        boolean closed;

        @Override
        public Integer zero() {
            return 0;
        }

        @Override
        public Integer add(Integer left, Integer right) {
            return left + right;
        }

        @Override
        public Integer subtract(Integer left, Integer right) {
            return left - right;
        }

        @Override
        public Integer contribution(String member, Integer at) {
            snapshots.add(member + "@" + at);
            return events.stream()
                    .filter(event -> event.member().equals(member) && event.at() <= at)
                    .mapToInt(Event::amount)
                    .sum();
        }

        @Override
        public Stream<Change<String, Integer>> changes(Set<String> members, Integer after, Integer through) {
            requested = members;
            fetches++;
            return events.stream()
                    .filter(event -> members.contains(event.member()) && event.at() > after && event.at() <= through)
                    .<Change<String, Integer>>map(event -> event.unsafe()
                            ? new Recompute<>(event.member())
                            : new Delta<>(event.member(), event.amount()))
                    .onClose(() -> closed = true);
        }
    }

    @Test
    void usesOnlyDeltasForUnchangedMembers() {
        var source = new TestSource();
        var aggregation = new IncrementalAggregation<>(source);
        var baseline = aggregation.compute(Set.of("a", "b"), 1);
        source.snapshots.clear();

        var updated = aggregation.advance(baseline, Set.of("a", "b"), 2);

        assertThat(updated.value()).isEqualTo(37);
        assertThat(updated.at()).isEqualTo(2);
        assertThat(source.snapshots).isEmpty();
        assertThat(source.requested).containsExactlyInAnyOrder("a", "b");
        assertThat(source.fetches).isEqualTo(1);
        assertThat(source.closed).isTrue();
        assertThat(baseline.value()).isEqualTo(30);
    }

    @Test
    void updatesMembershipAndRecomputesOnlyUnsafeMembers() {
        var source = new TestSource();
        var aggregation = new IncrementalAggregation<>(source);
        var baseline = aggregation.compute(Set.of("a", "b"), 1);
        source.snapshots.clear();

        var updated = aggregation.advance(baseline, Set.of("b", "c"), 3);

        assertThat(updated.value()).isEqualTo(35);
        assertThat(source.requested).containsExactly("b");
        assertThat(source.snapshots).containsExactlyInAnyOrder("a@1", "b@1", "b@3", "c@3");
        assertThat(updated.value())
                .isEqualTo(aggregation.compute(Set.of("b", "c"), 3).value());
    }

    @Test
    void combinesMultipleDeltasAndDiscardsDeltasForUnsafeMembers() {
        var source = new TestSource();
        var aggregation = new IncrementalAggregation<>(source);
        var baseline = aggregation.compute(Set.of("a", "b"), 1);
        source.snapshots.clear();

        var updated = aggregation.advance(baseline, Set.of("a", "b"), 4);

        assertThat(updated.value()).isEqualTo(24);
        assertThat(source.snapshots).containsExactlyInAnyOrder("b@1", "b@4");
    }

    @Test
    void handlesEmptyAndUnchangedIntervalsWithoutFetchingEvents() {
        var source = new TestSource();
        var aggregation = new IncrementalAggregation<>(source);
        var members = new HashSet<>(Set.of("a"));
        var baseline = aggregation.compute(members, 1);
        members.clear();

        var same = aggregation.advance(baseline, Set.of("a"), 1);
        var removed = aggregation.advance(same, Set.of(), 2);
        var added = aggregation.advance(removed, Set.of("c"), 3);

        assertThat(baseline.members()).containsExactly("a");
        assertThat(same.value()).isEqualTo(10);
        assertThat(removed.value()).isZero();
        assertThat(added.value()).isEqualTo(33);
        assertThat(source.fetches).isZero();
        assertThatThrownBy(() -> aggregation.advance(added, Set.of("c"), 2))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsChangesForUnrequestedMembersAndClosesStream() {
        var source = new TestSource() {
            @Override
            public Stream<Change<String, Integer>> changes(Set<String> members, Integer after, Integer through) {
                return Stream.<Change<String, Integer>>of(new Delta<>("other", 1))
                        .onClose(() -> closed = true);
            }
        };
        var aggregation = new IncrementalAggregation<>(source);
        var baseline = aggregation.compute(Set.of("a"), 1);

        assertThatThrownBy(() -> aggregation.advance(baseline, Set.of("a"), 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(source.closed).isTrue();
    }

    @Test
    void matchesEmployeeSnapshotsAcrossMembershipChangesAndARevert() {
        var fixture = new IncrementalAggregationFixture();
        var aggregation = fixture.rollup();
        var initial = aggregation.compute(fixture.membersAt(1), 1);

        assertThat(initial.value()).isEqualTo(300);
        assertThat(initial.value()).isEqualTo(fixture.fullRollup(1));

        fixture.snapshotReads().clear();
        fixture.eventReads().clear();
        var withDeltas = aggregation.advance(initial, fixture.membersAt(2), 2);

        assertThat(withDeltas.value()).isEqualTo(365);
        assertThat(withDeltas.value()).isEqualTo(fixture.fullRollup(2));
        assertThat(fixture.eventReads()).containsExactly(Set.of(10, 20));
        assertThat(fixture.snapshotReads()).isEmpty();

        fixture.snapshotReads().clear();
        fixture.eventReads().clear();
        var withMembershipAndRevert = aggregation.advance(withDeltas, fixture.membersAt(3), 3);

        assertThat(withMembershipAndRevert.members())
                .containsExactlyInAnyOrder(
                        new IncrementalAggregationFixture.Employee(20), new IncrementalAggregationFixture.Employee(30));
        assertThat(withMembershipAndRevert.value()).isEqualTo(275);
        assertThat(withMembershipAndRevert.value()).isEqualTo(fixture.fullRollup(3));
        assertThat(fixture.eventReads()).containsExactly(Set.of(20));
        assertThat(fixture.snapshotReads()).containsExactlyInAnyOrder("10@2", "20@2", "20@3", "30@3");
    }
}
