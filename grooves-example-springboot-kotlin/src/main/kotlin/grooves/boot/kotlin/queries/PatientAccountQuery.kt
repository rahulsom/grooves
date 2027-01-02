package grooves.boot.kotlin.queries

import com.github.rahulsom.grooves.test.EventCursor
import grooves.boot.kotlin.domain.Patient
import grooves.boot.kotlin.domain.PatientAccount
import grooves.boot.kotlin.domain.PatientEvent
import grooves.boot.kotlin.repositories.PatientAccountRepository
import grooves.boot.kotlin.repositories.PatientEventRepository
import org.springframework.stereotype.Component

// tag::documented[]
@Component
class PatientAccountQuery(
    patientEventRepository: PatientEventRepository,
    private val patientAccountRepository: PatientAccountRepository,
) : PatientQuery<PatientAccount>(patientEventRepository) {
    override fun getSnapshot(
        patient: Patient,
        cutoff: EventCursor,
    ) = cutoff.timestamp()?.let {
        patientAccountRepository.findFirstByAggregateIdAndLastEventTimestampLessThanEqualOrderByLastEventPositionDesc(
            patient.id!!,
            it,
        )
    } ?: patientAccountRepository.findFirstByAggregateIdAndLastEventPositionLessThanOrderByLastEventPositionDesc(
        patient.id!!,
        cutoff.position(),
    )

    override fun createEmptySnapshot() = PatientAccount()

    // end::documented[]

    // tag::account-events[]
    override fun applyEvent(
        event: PatientEvent.Applicable,
        snapshot: PatientAccount,
    ) {
        when (event) {
            is PatientEvent.Applicable.Created -> {
                if (event.aggregateId == snapshot.aggregateId) {
                    snapshot.name = event.name
                }
            }

            is PatientEvent.Applicable.ProcedurePerformed -> {
                snapshot.balance = snapshot.balance.add(event.cost)
            }

            is PatientEvent.Applicable.PaymentMade -> {
                snapshot.balance = snapshot.balance.subtract(event.amount)
                snapshot.moneyMade = snapshot.moneyMade.add(event.amount)
            }
        }
    }
    // end::account-events[]
}