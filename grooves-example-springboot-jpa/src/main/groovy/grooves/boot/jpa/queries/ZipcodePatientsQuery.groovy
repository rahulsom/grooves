package grooves.boot.jpa.queries

import com.github.rahulsom.grooves.EventType
import com.github.rahulsom.grooves.GroovesQueryBuilder
import com.github.rahulsom.grooves.test.EventCursor
import grooves.boot.jpa.domain.*
import grooves.boot.jpa.repositories.ZipcodeEventRepository
import grooves.boot.jpa.repositories.ZipcodePatientsRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

import static com.github.rahulsom.grooves.EventApplyOutcome.CONTINUE

@Transactional
@Component
class ZipcodePatientsQuery {
    @Autowired ZipcodeEventRepository zipcodeEventRepository
    @Autowired ZipcodePatientsRepository zipcodePatientsRepository

    ZipcodePatients computeSnapshot(Zipcode zipcode, long version) {
        replay(zipcode, EventCursor.atVersion(version))
    }

    ZipcodePatients computeSnapshot(Zipcode zipcode, Date date) {
        replay(zipcode, EventCursor.atDate(date))
    }

    private ZipcodePatients replay(Zipcode zipcode, EventCursor cutoff) {
        GroovesQueryBuilder.<Zipcode, EventCursor, ZipcodePatients, ZipcodeEvent, Long>builder()
                .snapshotProvider(this::getSnapshot)
                .emptySnapshotProvider { owner ->
                    new ZipcodePatients(aggregateId: owner.id, deprecatesIds: '', joinedIds: '')
                }
                .eventsProvider { aggregates, at, snapshot ->
                    aggregates.stream().flatMap { aggregate ->
                        Date timestamp = at?.timestamp()
                        def events = timestamp == null ?
                                zipcodeEventRepository.getUncomputedEventsByVersion(
                                aggregate, snapshot.lastEventPosition, at == null ? Long.MAX_VALUE : at.position()) :
                                snapshot.lastEventTimestamp == null ?
                                zipcodeEventRepository.getUncomputedEventsUntilDate(aggregate, timestamp) :
                                zipcodeEventRepository.getUncomputedEventsByDateRange(
                                aggregate, snapshot.lastEventTimestamp, timestamp)
                        events.sort { it.position }.stream()
                    }
                }
                .eventClassifier { EventType.Normal }
                .eventIdProvider { it.id }
                .revertedEventProvider {
                    throw new IllegalArgumentException('Zipcode events do not include reverts')
                }
                .deprecatedByProvider {
                    throw new IllegalArgumentException('Zipcode events do not include merges')
                }
                .deprecator { snapshot, event -> }
                .eventVersionProvider { event ->
                    new EventCursor(event.position, event.timestamp)
                }
                .snapshotVersionSetter { snapshot, cursor ->
                    snapshot.lastEventPosition = cursor.position()
                    snapshot.lastEventTimestamp = cursor.timestamp()
                }
                .applyMoreEventsPredicate { true }
                .exceptionHandler { exception, snapshot, event ->
                    throw exception
                }
                // tag::joins[]
                .eventHandler { event, snapshot ->
                    switch (event) {
                        case ZipcodeGotPatient:
                            snapshot.addJoinedAggregate(event.patient)
                            break
                        case ZipcodeLostPatient:
                            snapshot.removeJoinedAggregate(event.patient)
                            break
                    }
                    CONTINUE
                }
                // end::joins[]
                .build()
                .toQuery()
                .computeSnapshot(zipcode, cutoff)
    }

    private ZipcodePatients getSnapshot(Zipcode zipcode, EventCursor at) {
        def snapshots = at.timestamp() == null ?
                zipcodePatientsRepository.findAllByAggregateIdAndLastEventPositionLessThan(zipcode.id, at.position()) :
                zipcodePatientsRepository.findAllByAggregateIdAndLastEventTimestampLessThan(zipcode.id, at.timestamp())
        def snapshot = snapshots.max { it.lastEventPosition }
        snapshot == null ? null : new ZipcodePatients(
                id: snapshot.id,
                aggregateId: snapshot.aggregateId,
                deprecatesIds: snapshot.deprecatesIds,
                joinedIds: snapshot.joinedIds,
                lastEventPosition: snapshot.lastEventPosition,
                lastEventTimestamp: snapshot.lastEventTimestamp)
    }
}
