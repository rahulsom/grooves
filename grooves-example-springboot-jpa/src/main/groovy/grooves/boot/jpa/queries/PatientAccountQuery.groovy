package grooves.boot.jpa.queries

import com.github.rahulsom.grooves.EventApplyOutcome
import com.github.rahulsom.grooves.test.EventCursor
import grooves.boot.jpa.domain.*
import grooves.boot.jpa.repositories.PatientAccountRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

import static com.github.rahulsom.grooves.EventApplyOutcome.CONTINUE

@Transactional
@Component
// tag::documented[]
class PatientAccountQuery extends PatientQuery<PatientAccount> {

    @Autowired PatientAccountRepository patientAccountRepository

    @Override
    protected PatientAccount getSnapshot(Patient patient, EventCursor cutoff) {
        def snapshots = cutoff.timestamp() == null ?
                patientAccountRepository.findAllByAggregateIdAndLastEventPositionLessThan(
                patient.id, cutoff.position()) :
                patientAccountRepository.findAllByAggregateIdAndLastEventTimestampLessThan(
                patient.id, cutoff.timestamp())
        def snapshot = snapshots.max { it.lastEventPosition }
        snapshot == null ? null : detachSnapshot(snapshot)
    }

    @Override
    protected PatientAccount emptySnapshot() {
        new PatientAccount()
    }

    // end::documented[]

    // tag::account-events[]
    @Override
    protected EventApplyOutcome applyEvent(PatientEvent event, PatientAccount snapshot) {
        switch (event) {
            case PatientCreated:
                if (snapshot.aggregate == event.aggregate) {
                    snapshot.name = event.name
                }
                break
            case ProcedurePerformed:
                snapshot.balance += event.cost
                break
            case PaymentMade:
                snapshot.balance -= event.amount
                snapshot.moneyMade += event.amount
                break
            default:
                throw new IllegalArgumentException("Unexpected event ${event.class.name}")
        }
        CONTINUE
    }

    // end::account-events[]

    // tag::account-copy[]
    private PatientAccount detachSnapshot(PatientAccount snapshot) {
        def retval = new PatientAccount(
                lastEventPosition: snapshot.lastEventPosition,
                lastEventTimestamp: snapshot.lastEventTimestamp,
                deprecatedBy: snapshot.deprecatedBy,
                aggregate: snapshot.aggregate,
                processingErrors: snapshot.processingErrors,
                name: snapshot.name,
                balance: snapshot.balance,
                moneyMade: snapshot.moneyMade,
        )
        snapshot.deprecates.each { retval.deprecates.add it }
        retval
    }
    // end::account-copy[]
}
