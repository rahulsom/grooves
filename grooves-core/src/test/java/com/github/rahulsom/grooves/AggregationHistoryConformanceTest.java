package com.github.rahulsom.grooves;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.IncrementalAggregation.Change;
import com.github.rahulsom.grooves.IncrementalAggregation.Delta;
import com.github.rahulsom.grooves.IncrementalAggregation.Recompute;
import com.github.rahulsom.grooves.IncrementalAggregation.Source;
import com.github.rahulsom.grooves.formal.AggregationHistoryState;
import com.github.rahulsom.grooves.impl.RevertReplay;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class AggregationHistoryConformanceTest {
    private static final Set<Integer> MEMBERS = Set.of(1, 2);

    private record Event(int member, int at, int amount, int reverts, boolean importEvent) {
        Change<Integer, Integer> change() {
            return reverts != 0 || importEvent ? new Recompute<>(member) : new Delta<>(member, amount);
        }
    }

    @Test
    void matchesTlcAcrossSuccessiveAdvances() {
        try (var states = AggregationHistoryState.stream()) {
            var cases = states.filter(AggregationHistoryState::done).distinct().toList();
            assertThat(cases)
                    .anyMatch(state -> state.cutoffs().equals(List.of(1, 4, 5))
                            && state.actions().equals(List.of(1, 2))
                            && state.membership().equals(List.of(3, 3, 3)))
                    .anyMatch(state -> state.cutoffs().equals(List.of(1, 1, 5))
                            && state.membership().equals(List.of(1, 2, 3)));
            cases.forEach(AggregationHistoryConformanceTest::assertAdvances);
        }
    }

    private static void assertAdvances(AggregationHistoryState state) {
        var rollup = new IncrementalAggregation<>(new HistorySource(events(state.actions())));
        var result = rollup.compute(
                members(state.membership().getFirst()), state.cutoffs().getFirst());
        assertThat(result.value())
                .as("initial value for %s", state)
                .isEqualTo(state.totals().getFirst());

        for (int i = 1; i < state.cutoffs().size(); i++) {
            int at = state.cutoffs().get(i);
            var members = members(state.membership().get(i));
            result = rollup.advance(result, members, at);
            assertThat(result).as("step %s for %s", i, state).isEqualTo(rollup.compute(members, at));
            assertThat(result.value())
                    .as("TLC value at step %s for %s", i, state)
                    .isEqualTo(state.totals().get(i));
        }
    }

    private static Set<Integer> members(int mask) {
        return MEMBERS.stream().filter(member -> (mask & member) != 0).collect(Collectors.toSet());
    }

    private static List<Event> events(List<Integer> actions) {
        var events = new ArrayList<Event>();
        for (int member : MEMBERS) {
            events.add(new Event(member, 1, 2 * member, 0, false));
            events.add(new Event(member, 2, member, 0, false));
            var special = switch (actions.get(member - 1)) {
                case 0 -> new Event(member, 3, -member, 0, false);
                case 1 -> new Event(member, 3, 0, 1, false);
                case 2 -> new Event(member, 3, 5 * member, 0, true);
                default -> throw new AssertionError(actions);
            };
            events.add(special);
            events.add(new Event(member, 4, 3 * member, 0, false));
            events.add(
                    special.reverts() != 0 || special.importEvent()
                            ? new Event(member, 5, 0, 3, false)
                            : new Event(member, 5, member, 0, false));
        }
        return events;
    }

    private record HistorySource(List<Event> events) implements Source<Integer, Integer, Integer> {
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
        public Integer contribution(Integer member, Integer at) {
            var history = events.stream()
                    .filter(event -> event.member() == member && event.at() <= at)
                    .toList();
            return RevertReplay.forwardEvents(
                            history,
                            event -> event.reverts() != 0,
                            revert -> history.get(revert.reverts() - 1),
                            Event::at)
                    .orElseThrow()
                    .stream()
                    .mapToInt(Event::amount)
                    .sum();
        }

        @Override
        public Stream<Change<Integer, Integer>> changes(Set<Integer> members, Integer after, Integer through) {
            return events.stream()
                    .filter(event -> members.contains(event.member()) && after < event.at() && event.at() <= through)
                    .map(Event::change);
        }
    }
}
