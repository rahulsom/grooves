package com.github.rahulsom.grooves;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.functions.EventsProvider;
import com.github.rahulsom.grooves.impl.RevertReplay;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MergeHistoryReplayTest {
    private record Event(@Nullable Integer id, int version, EventType type, String name) {}

    private record Snapshot(List<String> applied, List<String> deprecated) {
        Snapshot() {
            this(new ArrayList<>(), new ArrayList<>());
        }
    }

    private static final Event MERGE = new Event(10, 10, EventType.Deprecates, "source");
    private static final Event CONVERSE = new Event(11, 9, EventType.DeprecatedBy, "target");

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void skipsMergeWhenAnEarlierEventStopsReplay(boolean returnFromHandler) {
        var stop = new Event(5, 5, EventType.Normal, "stop");
        var earlierSource = new Event(2, 2, EventType.Normal, "source event");
        var reads = new ArrayList<Event>();
        var query = query(
                List.of(stop, MERGE),
                Map.of(MERGE, List.of(earlierSource, CONVERSE)),
                Map.of(),
                reads,
                snapshot -> returnFromHandler || snapshot.applied().isEmpty(),
                (event, snapshot) -> {
                    snapshot.applied().add(event.name());
                    return returnFromHandler ? EventApplyOutcome.RETURN : EventApplyOutcome.CONTINUE;
                });

        var result = query.computeSnapshot("target", 10);
        assertThat(result.applied()).containsExactly("stop");
        assertThat(result.deprecated()).isEmpty();
        assertThat(reads).isEmpty();
    }

    @Test
    void resolvesAnImportedRevertTargetWithoutLoadingARevertedMerge() {
        var source = new Event(2, 2, EventType.Normal, "reverted source event");
        var retained = new Event(3, 3, EventType.Normal, "retained source event");
        var canceledMerge = new Event(8, 8, EventType.Deprecates, "canceled merge");
        var revertMerge = new Event(12, 12, EventType.Revert, "revert merge");
        var revertSource = new Event(13, 13, EventType.Revert, "revert imported event");
        var reads = new ArrayList<Event>();
        var query = query(
                List.of(canceledMerge, MERGE, revertMerge, revertSource),
                Map.of(MERGE, List.of(source, retained, CONVERSE)),
                Map.of(revertSource, source, revertMerge, canceledMerge),
                reads,
                snapshot -> true,
                MergeHistoryReplayTest::apply);

        var result = query.computeSnapshot("target", 13);
        assertThat(result.applied()).containsExactly(retained.name());
        assertThat(result.deprecated()).containsExactly("source");
        assertThat(reads).containsExactly(MERGE);
    }

    @Test
    void keepsDistinctIdlessEventsAndDeduplicatesRepeatedInstances() {
        var target = new Event(null, 5, EventType.Normal, "target event");
        var first = new Event(null, 2, EventType.Normal, "source event");
        var second = new Event(null, 2, EventType.Normal, "source event");
        var query = query(
                List.of(target, MERGE),
                Map.of(MERGE, List.of(first, second, first, CONVERSE)),
                Map.of(),
                new ArrayList<>(),
                snapshot -> true,
                MergeHistoryReplayTest::apply);

        var result = query.computeSnapshot("target", 10);
        assertThat(first).isEqualTo(second).isNotSameAs(second);
        assertThat(result.applied()).containsExactly("source event", "source event", "target event");
    }

    @Test
    void repeatedRevertsCanCancelTheSameIdlessEvent() {
        var target = new Event(null, 1, EventType.Normal, "target");
        var first = new Event(2, 2, EventType.Revert, "first revert");
        var second = new Event(3, 3, EventType.Revert, "second revert");

        var result = RevertReplay.forwardEvents(
                List.of(target, first, second), event -> event.type() == EventType.Revert, event -> target, Event::id);

        assertThat(result).hasValue(List.of());
    }

    private static EventApplyOutcome apply(Event event, Snapshot snapshot) {
        snapshot.applied().add(event.name());
        return EventApplyOutcome.CONTINUE;
    }

    private static GroovesQuery<String, Integer, Snapshot> query(
            List<Event> history,
            Map<Event, List<Event>> imports,
            Map<Event, Event> revertTargets,
            List<Event> reads,
            Predicate<Snapshot> shouldApply,
            BiFunction<Event, Snapshot, EventApplyOutcome> handler) {
        var events = new EventsProvider<String, Integer, Snapshot, Event>() {
            @Override
            public Stream<Event> invoke(List<String> aggregates, @Nullable Integer at, Snapshot snapshot) {
                return history.stream();
            }

            @Override
            public boolean replayMergeHistory() {
                return true;
            }

            @Override
            public Stream<Event> beforeMerge(Event event) {
                reads.add(event);
                return imports.get(event).stream();
            }

            @Override
            public List<Event> orderMergedEvents(List<Event> events) {
                return events.stream()
                        .sorted(Comparator.comparingInt(Event::version))
                        .toList();
            }
        };
        return GroovesQueryBuilder.<String, Integer, Snapshot, Event, Integer>builder()
                .snapshotProvider((aggregate, at) -> null)
                .emptySnapshotProvider(aggregate -> new Snapshot())
                .eventsProvider(events)
                .eventClassifier(Event::type)
                .eventIdProvider(Event::id)
                .eventVersionProvider(Event::version)
                .snapshotVersionSetter((snapshot, at) -> {})
                .applyMoreEventsPredicate(shouldApply::test)
                .eventHandler(handler::apply)
                .exceptionHandler((exception, snapshot, event) -> {
                    throw new AssertionError(exception);
                })
                .deprecatedByProvider(event -> new DeprecatedByResult<>(event.name(), CONVERSE.id()))
                .deprecator((snapshot, event) -> snapshot.deprecated().add(event.name()))
                .revertedEventProvider(revertTargets::get)
                .build()
                .toQuery();
    }
}
