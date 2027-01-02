package grooves.boot.kotlin.queries

import com.github.rahulsom.grooves.DeprecatedByResult
import com.github.rahulsom.grooves.EventApplyOutcome.CONTINUE
import com.github.rahulsom.grooves.EventType
import com.github.rahulsom.grooves.GroovesResult
import com.github.rahulsom.grooves.ReactiveGroovesQueryBuilder
import com.github.rahulsom.grooves.rx.ReactiveEventsProvider
import com.github.rahulsom.grooves.test.EventCursor
import grooves.boot.kotlin.domain.Patient
import grooves.boot.kotlin.domain.PatientEvent
import grooves.boot.kotlin.domain.PatientSnapshot
import grooves.boot.kotlin.repositories.PatientEventRepository
import org.slf4j.LoggerFactory
import reactor.adapter.JdkFlowAdapter.flowPublisherToFlux
import reactor.adapter.JdkFlowAdapter.publisherToFlowPublisher
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.util.Date
import java.util.Optional

abstract class PatientQuery<S : PatientSnapshot>(
    private val eventRepository: PatientEventRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    protected abstract fun getSnapshot(
        patient: Patient,
        cutoff: EventCursor,
    ): Mono<S>

    protected abstract fun createEmptySnapshot(): S

    protected abstract fun applyEvent(
        event: PatientEvent.Applicable,
        snapshot: S,
    )

    // tag::documented[]
    private val query =
        ReactiveGroovesQueryBuilder
            .builder<Patient, EventCursor, S, PatientEvent, String>()
            .snapshotProvider { patient, at -> publisherToFlowPublisher(getSnapshot(patient, at)) }
            .blockingEmptySnapshotProvider { patient -> createEmptySnapshot().apply { aggregateId = patient.id } }
            .eventsProvider(patientEvents())
            .eventClassifier { event ->
                when (event) {
                    is PatientEvent.Applicable -> EventType.Normal
                    is PatientEvent.Reverted -> EventType.Revert
                    is PatientEvent.PatientDeprecates -> EventType.Deprecates
                    is PatientEvent.PatientDeprecatedBy -> EventType.DeprecatedBy
                }
            }.eventIdProvider { requireNotNull(it.id) }
            .revertedEventProvider { event ->
                publisherToFlowPublisher(eventRepository.findById((event as PatientEvent.Reverted).revertedEventId))
            }.deprecatedByProvider { event ->
                val counterpart =
                    when (event) {
                        is PatientEvent.PatientDeprecates -> DeprecatedByResult(event.deprecated, requireNotNull(event.converseId))
                        is PatientEvent.PatientDeprecatedBy -> DeprecatedByResult(event.deprecator, event.converseId)
                        else -> error("Unexpected merge marker $event")
                    }
                publisherToFlowPublisher(Mono.just(counterpart))
            }.deprecator { snapshot, event ->
                snapshot.deprecatesIds.add(requireNotNull((event as PatientEvent.PatientDeprecates).deprecated.id))
            }.eventVersionProvider { EventCursor(it.position, it.timestamp) }
            .snapshotVersionSetter { snapshot, cursor ->
                snapshot.lastEventPosition = cursor.position()
                snapshot.lastEventTimestamp = cursor.timestamp()
            }.applyMoreEventsPredicate { true }
            .exceptionHandler { exception, _, event ->
                log.error("Error applying event {}", event.id, exception)
                CONTINUE
            }.blockingEventHandler { event, snapshot ->
                applyEvent(event as PatientEvent.Applicable, snapshot)
                CONTINUE
            }.build()
            .toQuery()
    // end::documented[]

    fun computeSnapshot(
        patient: Patient,
        version: Long,
    ): Mono<S> = computeSnapshot(patient, EventCursor.atVersion(version))

    fun computeSnapshot(
        patient: Patient,
        date: Date,
    ): Mono<S> = computeSnapshot(patient, EventCursor.atDate(date))

    private fun computeSnapshot(
        patient: Patient,
        cutoff: EventCursor,
    ): Mono<S> =
        flowPublisherToFlux(query.computeSnapshot(patient, cutoff, false)).single().flatMap { result ->
            when (result) {
                is GroovesResult.Success -> {
                    Mono.just(result.snapshot())
                }

                is GroovesResult.Redirect -> {
                    val at = result.at()
                    val bound =
                        if (cutoff.timestamp() == null) {
                            EventCursor.atVersion(at.position())
                        } else {
                            EventCursor.atDate(requireNotNull(at.timestamp()))
                        }
                    computeSnapshot(result.aggregate(), bound)
                }
            }
        }

    private fun patientEvents() =
        object : ReactiveEventsProvider<Patient, EventCursor, S, PatientEvent> {
            override fun invoke(
                aggregates: List<Patient>,
                at: EventCursor?,
                snapshot: S,
            ) = publisherToFlowPublisher(
                Flux.fromIterable(aggregates).concatMap { patient ->
                    val id = requireNotNull(patient.id)
                    val until = at?.timestamp()
                    val since = snapshot.lastEventTimestamp
                    val events =
                        when {
                            until == null -> {
                                eventRepository.findAllByPositionRange(
                                    id,
                                    snapshot.lastEventPosition,
                                    at?.position() ?: Long.MAX_VALUE,
                                )
                            }

                            since != null -> {
                                eventRepository.findAllByTimestampRange(id, since, until)
                            }

                            else -> {
                                eventRepository.findAllByAggregateIdAndTimestampLessThanEqual(id, until)
                            }
                        }
                    events.sort(compareBy(PatientEvent::position))
                },
            )

            override fun replayMergeHistory() = true

            override fun beforeMerge(merge: PatientEvent) =
                Optional.of(
                    publisherToFlowPublisher(
                        eventRepository
                            .findById(requireNotNull((merge as PatientEvent.PatientDeprecates).converseId))
                            .flatMapMany { marker ->
                                eventRepository
                                    .findAllByPositionRange(requireNotNull(marker.aggregateId), 0L, marker.position)
                                    .sort(compareBy(PatientEvent::position))
                            },
                    ),
                )

            override fun orderMergedEvents(events: List<PatientEvent>) = events.sortedBy(PatientEvent::timestamp)
        }
}