package com.github.rahulsom.grooves;

import static com.github.rahulsom.grooves.AcceptanceTestFixture.createQuery;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.AcceptanceTestFixture.Aggregate;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Event;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Snapshot;
import com.github.rahulsom.grooves.AcceptanceTestFixture.Storable;
import com.github.rahulsom.grooves.formal.RevertReplayState;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class RevertReplayConformanceTest {
    @Test
    void matchesCompletedTlcReplays() {
        try (var quiet = MDC.putCloseable("bulkReplay", "true");
                var states = RevertReplayState.stream()) {
            var completed = states.filter(RevertReplayState::done).distinct().toList();
            assertThat(completed)
                    .anyMatch(state -> state.history().isEmpty())
                    .anyMatch(state -> state.cachedThrough() > 0
                            && state.cachedThrough() == state.history().size())
                    .anyMatch(state -> state.history().equals(List.of(0, 1, 1, 2)) && state.cachedThrough() == 1);
            completed.forEach(this::assertReplay);
        }
    }

    private void assertReplay(RevertReplayState state) {
        int version = state.history().size();
        var objects = new ArrayList<Storable>();
        for (int id = 1; id <= version; id++) {
            int target = state.history().get(id - 1);
            var type = target == 0 ? EventType.Normal : EventType.Revert;
            objects.add(new Event(id, 1, type, id, Integer.toString(target == 0 ? id : target)));
        }
        if (state.cachedThrough() > 0) {
            objects.add(new Snapshot(1, state.cachedThrough(), summary(state.cachedApplied()), new ArrayList<>()));
        }

        var snapshot = createQuery(objects.toArray(Storable[]::new)).computeSnapshot(new Aggregate(1), version);
        assertThat(snapshot.getSummary())
                .as("history %s with snapshot at version %s", state.history(), state.cachedThrough())
                .isEqualTo(summary(state.applied()));
        assertThat(snapshot.getVersion())
                .as("version for history %s with snapshot at version %s", state.history(), state.cachedThrough())
                .isEqualTo(version);
    }

    private String summary(List<Integer> eventIds) {
        return eventIds.stream().map(id -> id + ",").collect(Collectors.joining());
    }
}
