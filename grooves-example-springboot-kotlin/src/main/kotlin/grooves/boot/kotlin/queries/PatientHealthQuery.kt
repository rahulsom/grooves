package grooves.boot.kotlin.queries

import com.github.rahulsom.grooves.test.EventCursor
import grooves.boot.kotlin.domain.Patient
import grooves.boot.kotlin.domain.PatientEvent
import grooves.boot.kotlin.domain.PatientHealth
import grooves.boot.kotlin.domain.Procedure
import grooves.boot.kotlin.repositories.PatientEventRepository
import grooves.boot.kotlin.repositories.PatientHealthRepository
import org.springframework.stereotype.Component

// tag::documented[]
@Component
class PatientHealthQuery(
    patientEventRepository: PatientEventRepository,
    private val patientHealthRepository: PatientHealthRepository,
) : PatientQuery<PatientHealth>(patientEventRepository) {
    override fun getSnapshot(
        patient: Patient,
        cutoff: EventCursor,
    ) = cutoff.timestamp()?.let {
        patientHealthRepository.findFirstByAggregateIdAndLastEventTimestampLessThanEqualOrderByLastEventPositionDesc(
            patient.id!!,
            it,
        )
    } ?: patientHealthRepository.findFirstByAggregateIdAndLastEventPositionLessThanOrderByLastEventPositionDesc(
        patient.id!!,
        cutoff.position(),
    )

    override fun createEmptySnapshot() = PatientHealth()

    override fun applyEvent(
        event: PatientEvent.Applicable,
        snapshot: PatientHealth,
    ) {
        when (event) {
            is PatientEvent.Applicable.Created -> {
                if (event.aggregateId == snapshot.aggregateId) {
                    snapshot.name = event.name
                }
            }

            is PatientEvent.Applicable.ProcedurePerformed -> {
                snapshot.procedures.add(Procedure(event.code, event.timestamp))
            }

            is PatientEvent.Applicable.PaymentMade -> {
                Unit
            }
        }
    }
}
// end::documented[]