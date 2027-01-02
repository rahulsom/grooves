package grooves.example.javaee.queries;

import static com.github.rahulsom.grooves.EventApplyOutcome.CONTINUE;
import static io.reactivex.rxjava3.core.Flowable.fromPublisher;

import com.github.rahulsom.grooves.DeprecatedByResult;
import com.github.rahulsom.grooves.EventApplyOutcome;
import com.github.rahulsom.grooves.EventType;
import com.github.rahulsom.grooves.GroovesQueryBuilder;
import com.github.rahulsom.grooves.GroovesResult;
import com.github.rahulsom.grooves.functions.EventsProvider;
import com.github.rahulsom.grooves.test.EventCursor;
import grooves.example.javaee.Database;
import grooves.example.javaee.domain.Patient;
import grooves.example.javaee.domain.PatientDeprecatedBy;
import grooves.example.javaee.domain.PatientDeprecates;
import grooves.example.javaee.domain.PatientEvent;
import grooves.example.javaee.domain.PatientEventReverted;
import grooves.example.javaee.domain.PatientSnapshot;
import java.util.Comparator;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import org.apache.commons.lang3.SerializationUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Configures core replay for the in-memory patient snapshots.
 *
 * @param <SnapshotT> the type of snapshot to compute
 */
public interface CustomQuerySupport<SnapshotT extends PatientSnapshot> {
    Database getDatabase();

    Class<SnapshotT> getSnapshotClass();

    SnapshotT createEmptySnapshot();

    void addToDeprecates(SnapshotT snapshot, Patient deprecatedAggregate);

    EventApplyOutcome applyEvent(PatientEvent event, SnapshotT snapshot);

    default SnapshotT computeLatestSnapshot(Patient patient) {
        return computeSnapshot(patient, Long.MAX_VALUE);
    }

    default SnapshotT computeSnapshot(Patient patient, long version) {
        return computeSnapshot(patient, EventCursor.atVersion(version));
    }

    default SnapshotT computeSnapshot(Patient patient, Date date) {
        return computeSnapshot(patient, EventCursor.atDate(date));
    }

    // tag::documented[]
    private SnapshotT computeSnapshot(Patient patient, EventCursor cutoff) {
        var idlessEvents = new IdentityHashMap<PatientEvent, Object>();
        Function<PatientEvent, Object> eventId = event -> {
            var id = event.getId();
            return id != null ? id : idlessEvents.computeIfAbsent(event, ignored -> new Object());
        };
        var query = GroovesQueryBuilder.<Patient, EventCursor, SnapshotT, PatientEvent, Object>builder()
                .snapshotProvider(this::getSnapshot)
                .emptySnapshotProvider(this::emptySnapshot)
                .eventsProvider(eventsProvider())
                .eventClassifier(CustomQuerySupport::classify)
                .eventIdProvider(eventId::apply)
                .revertedEventProvider(event -> findEvent(((PatientEventReverted) event).getRevertedEventId()))
                .deprecatedByProvider(event -> {
                    if (event instanceof PatientDeprecates merge) {
                        var converse =
                                fromPublisher(merge.getConverseObservable()).blockingSingle();
                        var deprecated =
                                fromPublisher(merge.getDeprecatedObservable()).blockingSingle();
                        return new DeprecatedByResult<>(deprecated, eventId.apply(converse));
                    }
                    var marker = (PatientDeprecatedBy) event;
                    return new DeprecatedByResult<>(marker.getDeprecator(), eventId.apply(marker.getConverse()));
                })
                .deprecator((snapshot, event) -> addToDeprecates(snapshot, ((PatientDeprecates) event).getDeprecated()))
                .eventVersionProvider(event -> new EventCursor(event.getPosition(), event.getTimestamp()))
                .snapshotVersionSetter((snapshot, cursor) -> {
                    snapshot.setLastEventPosition(cursor.position());
                    snapshot.setLastEventTimestamp(cursor.timestamp());
                })
                .applyMoreEventsPredicate(this::shouldEventsBeApplied)
                .exceptionHandler(this::onException)
                .eventHandler(this::applyEvent)
                .build()
                .toQuery();

        var result = query.computeSnapshot(patient, cutoff, false);
        while (result instanceof GroovesResult.Redirect<SnapshotT, Patient, EventCursor> redirect) {
            var at = redirect.at();
            var bound = cutoff.timestamp() == null
                    ? EventCursor.atVersion(at.position())
                    : EventCursor.atDate(Objects.requireNonNull(at.timestamp()));
            result = query.computeSnapshot(redirect.aggregate(), bound, false);
        }
        return ((GroovesResult.Success<SnapshotT, Patient, EventCursor>) result).snapshot();
    }
    // end::documented[]

    default @Nullable SnapshotT getSnapshot(Patient aggregate, EventCursor cutoff) {
        var timestamp = cutoff.timestamp();
        return getDatabase()
                .snapshots(getSnapshotClass())
                .filter(snapshot -> Objects.equals(aggregate, snapshot.getAggregate()))
                .filter(snapshot -> {
                    var lastTimestamp = snapshot.getLastEventTimestamp();
                    return timestamp == null
                            ? snapshot.getLastEventPosition() < cutoff.position()
                            : lastTimestamp != null && !lastTimestamp.after(timestamp);
                })
                .max(Comparator.comparingLong(PatientSnapshot::getLastEventPosition))
                .map(SerializationUtils::clone)
                .orElse(null);
    }

    private SnapshotT emptySnapshot(Patient aggregate) {
        var snapshot = createEmptySnapshot();
        snapshot.setAggregate(aggregate);
        return snapshot;
    }

    private EventsProvider<Patient, EventCursor, SnapshotT, PatientEvent> eventsProvider() {
        return new EventsProvider<>() {
            @Override
            public Stream<PatientEvent> invoke(List<Patient> aggregates, @Nullable EventCursor at, SnapshotT snapshot) {
                return aggregates.stream().flatMap(aggregate -> getEvents(aggregate, at, snapshot));
            }

            @Override
            public boolean replayMergeHistory() {
                return true;
            }

            @Override
            public Stream<PatientEvent> beforeMerge(PatientEvent event) {
                return findEventsBefore(((PatientDeprecates) event).getConverse());
            }

            @Override
            public List<PatientEvent> orderMergedEvents(List<PatientEvent> events) {
                return events.stream()
                        .sorted(Comparator.comparing(PatientEvent::getTimestamp))
                        .toList();
            }
        };
    }

    // tag::account-history[]
    default Stream<PatientEvent> getEvents(Patient aggregate, @Nullable EventCursor at, SnapshotT snapshot) {
        var timestamp = at == null ? null : at.timestamp();
        return getDatabase()
                .events()
                .filter(event -> Objects.equals(aggregate, event.getAggregate()))
                .filter(event -> timestamp == null
                        ? event.getPosition() > snapshot.getLastEventPosition()
                                && (at == null || event.getPosition() <= at.position())
                        : Database.isTimestampInRange(
                                snapshot.getLastEventTimestamp(), event.getTimestamp(), timestamp))
                .sorted(Comparator.comparingLong(PatientEvent::getPosition));
    }

    // end::account-history[]

    default Stream<PatientEvent> findEventsBefore(PatientEvent marker) {
        var source = Objects.requireNonNull(marker.getAggregate());
        return getEvents(source, EventCursor.atVersion(marker.getPosition()), emptySnapshot(source));
    }

    private PatientEvent findEvent(Long id) {
        return getDatabase()
                .events()
                .filter(event -> Objects.equals(id, event.getId()))
                .findFirst()
                .orElseThrow();
    }

    private static EventType classify(PatientEvent event) {
        return switch (event) {
            case PatientEventReverted ignored -> EventType.Revert;
            case PatientDeprecates ignored -> EventType.Deprecates;
            case PatientDeprecatedBy ignored -> EventType.DeprecatedBy;
            default -> EventType.Normal;
        };
    }

    default boolean shouldEventsBeApplied(SnapshotT snapshot) {
        return true;
    }

    default EventApplyOutcome onException(Exception exception, SnapshotT snapshot, PatientEvent event) {
        LoggerFactory.getLogger(getClass()).error("Error computing snapshot", exception);
        return CONTINUE;
    }
}
