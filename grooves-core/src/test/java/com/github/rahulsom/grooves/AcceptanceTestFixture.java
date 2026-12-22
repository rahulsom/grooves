package com.github.rahulsom.grooves;

import com.github.rahulsom.grooves.GroovesQueryBuilder.GroovesQueryBuilderBuilder;
import com.github.rahulsom.grooves.functions.SnapshotProvider;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;

public class AcceptanceTestFixture {
    @AllArgsConstructor
    @Getter
    public static class Aggregate {
        private int id;

        @Override
        public String toString() {
            return MessageFormat.format("A{0}", id);
        }
    }

    public interface Storable {}

    @AllArgsConstructor
    @Getter
    public static class Event implements Storable {
        private int id;
        private int aggregateId;
        private EventType eventType;

        @NonNull
        public EventType getEventType() {
            return eventType;
        }

        private int version;
        private String data;

        @Override
        public String toString() {
            return MessageFormat.format("A{1}.E{0}-{2}-{3}", id, aggregateId, eventType, version);
        }
    }

    @AllArgsConstructor
    @Getter
    @Setter
    public static class Snapshot implements Storable {
        private int aggregateId;
        private int version;
        private String summary;
        private List<String> deprecatedAggregates;

        @Override
        public String toString() {
            return MessageFormat.format("A{0}.S{1}", aggregateId, version);
        }
    }

    /**
     * Creates a {@link GroovesQuery} with a datastore based on objects passed to it.
     *
     * @param objects vararg of {@link Snapshot} or {@link Event}
     * @return The {@link GroovesQuery} to use for testing
     */
    @NotNull
    public static GroovesQuery<Aggregate, Integer, Snapshot> createQuery(Storable... objects) {
        return createQueryWithReadObserver(aggregates -> {}, objects);
    }

    static GroovesQuery<Aggregate, Integer, Snapshot> createQueryWithReadObserver(
            Consumer<List<Aggregate>> readObserver, Storable... objects) {
        return queryBuilder(readObserver, objects).build().toQuery();
    }

    static SnapshotProvider<Aggregate, Integer, Snapshot> mergeFreeSnapshot(Snapshot snapshot) {
        return new SnapshotProvider<>() {
            @Override
            public Snapshot invoke(Aggregate aggregate, Integer at) {
                return aggregate.getId() == snapshot.getAggregateId() && (at == null || at >= snapshot.getVersion())
                        ? snapshot
                        : null;
            }

            @Override
            public boolean hasMergeFreePrefix(Snapshot candidate) {
                return candidate == snapshot;
            }
        };
    }

    static GroovesQueryBuilderBuilder<Aggregate, Integer, Snapshot, Event, Integer> queryBuilder(
            Consumer<List<Aggregate>> readObserver, Storable... objects) {
        final var knownSnapshots = Arrays.stream(objects)
                .filter(Snapshot.class::isInstance)
                .map(it -> (Snapshot) it)
                .toList();
        final var events = Arrays.stream(objects)
                .filter(Event.class::isInstance)
                .map(it -> (Event) it)
                .toList();

        return GroovesQueryBuilder.<Aggregate, Integer, Snapshot, Event, Integer>builder()
                .snapshotProvider((aggregate, version) -> knownSnapshots.stream()
                        .filter(it -> it.getAggregateId() == aggregate.getId())
                        .sorted(Comparator.comparing(Snapshot::getVersion).reversed())
                        .filter(it -> version == null || it.getVersion() <= version)
                        .findFirst()
                        .orElse(null))
                .emptySnapshotProvider(aggregate -> new Snapshot(aggregate.getId(), 0, "", new ArrayList<>()))
                .eventsProvider((aggregates, version, lastSnapshot) -> {
                    readObserver.accept(aggregates);
                    return events.stream()
                            .filter(it -> aggregates.stream().anyMatch(x -> it.getAggregateId() == x.getId())
                                    && (version == null || it.getVersion() <= version)
                                    && it.getVersion() > lastSnapshot.getVersion())
                            .sorted(Comparator.comparing(Event::getVersion));
                })
                .exceptionHandler((exception, snapshot, event) -> {
                    snapshot.setSummary(snapshot.getSummary() + exception.getMessage() + ",");
                    return EventApplyOutcome.CONTINUE;
                })
                .eventHandler((event, snapshot) -> {
                    snapshot.setSummary(snapshot.getSummary() + event.getData() + ",");
                    return EventApplyOutcome.CONTINUE;
                })
                .eventClassifier(Event::getEventType)
                .eventVersionProvider(Event::getVersion)
                .applyMoreEventsPredicate(snapshot -> true)
                .deprecator((snapshot, event) ->
                        snapshot.getDeprecatedAggregates().add(event.getData().split(",")[0]))
                .snapshotVersionSetter(Snapshot::setVersion)
                .deprecatedByProvider(event -> {
                    final var ints = Arrays.stream(event.data.split(","))
                            .map(Integer::parseInt)
                            .toList();
                    return new DeprecatedByResult<>(new Aggregate(ints.get(0)), ints.get(1));
                })
                .revertedEventProvider(event -> events.stream()
                        .filter(it -> it.getId() == Integer.parseInt(event.data))
                        .findAny()
                        .orElse(null))
                .eventIdProvider(Event::getId);
    }
}
