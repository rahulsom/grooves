package grooves.boot.jpa.queries

import com.github.rahulsom.grooves.DeprecatedByResult
import com.github.rahulsom.grooves.EventApplyOutcome
import com.github.rahulsom.grooves.EventType
import com.github.rahulsom.grooves.GroovesQueryBuilder
import com.github.rahulsom.grooves.GroovesResult
import com.github.rahulsom.grooves.functions.EventsProvider
import com.github.rahulsom.grooves.test.EventCursor
import grooves.boot.jpa.domain.*
import grooves.boot.jpa.repositories.PatientEventRepository
import org.springframework.beans.factory.annotation.Autowired

import java.util.stream.Stream

import static com.github.rahulsom.grooves.EventApplyOutcome.CONTINUE

abstract class PatientQuery<S> {
    @Autowired PatientEventRepository patientEventRepository

    S computeLatestSnapshot(Patient patient) {
        computeSnapshot(patient, Long.MAX_VALUE)
    }

    S computeSnapshot(Patient patient, long version) {
        replay(patient, EventCursor.atVersion(version))
    }

    S computeSnapshot(Patient patient, Date date) {
        replay(patient, EventCursor.atDate(date))
    }

    protected abstract S getSnapshot(Patient patient, EventCursor cutoff)

    protected abstract S emptySnapshot()

    protected abstract EventApplyOutcome applyEvent(PatientEvent event, S snapshot)

    // tag::documented[]
    private S replay(Patient patient, EventCursor cutoff) {
        def query = GroovesQueryBuilder.<Patient, EventCursor, S, PatientEvent, Long>builder()
                .snapshotProvider(this::getSnapshot)
                .emptySnapshotProvider { owner ->
                    def snapshot = emptySnapshot()
                    snapshot.aggregate = owner
                    snapshot
                }
                .eventsProvider(new PatientEvents<S>(patientEventRepository))
                .eventClassifier { event ->
                    switch (event) {
                        case PatientEventReverted: return EventType.Revert
                        case PatientDeprecates: return EventType.Deprecates
                        case PatientDeprecatedBy: return EventType.DeprecatedBy
                        default: return EventType.Normal
                    }
                }
                .eventIdProvider { it.id }
                .revertedEventProvider { event ->
                    patientEventRepository.findById(event.revertedEventId).orElseThrow()
                }
                .deprecatedByProvider { event ->
                    def other = PatientDeprecates.isInstance(event) ? event.deprecated : event.deprecator
                    new DeprecatedByResult<>(other, event.converse.id)
                }
                .deprecator { snapshot, event ->
                    snapshot.deprecates << event.deprecated
                }
                .eventVersionProvider { event ->
                    new EventCursor(event.position, event.timestamp)
                }
                .snapshotVersionSetter { snapshot, cursor ->
                    snapshot.lastEventPosition = cursor.position()
                    snapshot.lastEventTimestamp = cursor.timestamp()
                }
                .applyMoreEventsPredicate { true }
                .exceptionHandler { exception, snapshot, event ->
                    snapshot.processingErrors++
                    CONTINUE
                }
                .eventHandler(this::applyEvent)
                .build()
                .toQuery()

        def result = query.computeSnapshot(patient, cutoff, false)
        while (GroovesResult.Redirect.isInstance(result)) {
            def at = result.at()
            def bound = cutoff.timestamp() == null ?
                    EventCursor.atVersion(at.position()) : EventCursor.atDate(at.timestamp())
            result = query.computeSnapshot(result.aggregate(), bound, false)
        }
        result.snapshot()
    }
    // end::documented[]

    private static class PatientEvents<S> implements EventsProvider<Patient, EventCursor, S, PatientEvent> {
        private final PatientEventRepository repository

        PatientEvents(PatientEventRepository repository) {
            this.repository = repository
        }

        @Override
        Stream<PatientEvent> invoke(List<Patient> aggregates, EventCursor at, S snapshot) {
            aggregates.stream().flatMap { patient ->
                Date timestamp = at?.timestamp()
                def events = timestamp == null ?
                        repository.getUncomputedEventsByVersion(
                        patient, snapshot.lastEventPosition, at == null ? Long.MAX_VALUE : at.position()) :
                        snapshot.lastEventTimestamp == null ?
                        repository.getUncomputedEventsUntilDate(patient, timestamp) :
                        repository.getUncomputedEventsByDateRange(patient, snapshot.lastEventTimestamp, timestamp)
                events.sort { it.position }.stream()
            }
        }

        @Override
        boolean replayMergeHistory() {
            true
        }

        @Override
        Stream<PatientEvent> beforeMerge(PatientEvent event) {
            def marker = ((PatientDeprecates) event).converse
            repository.getUncomputedEventsByVersion(marker.aggregate, 0L, marker.position).sort {
                it.position
            }.stream()
        }

        @Override
        List<PatientEvent> orderMergedEvents(List<PatientEvent> events) {
            events.sort(false) { it.timestamp }
        }
    }
}
