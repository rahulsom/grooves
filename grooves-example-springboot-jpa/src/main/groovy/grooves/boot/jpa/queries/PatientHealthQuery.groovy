package grooves.boot.jpa.queries

import com.github.rahulsom.grooves.EventApplyOutcome
import com.github.rahulsom.grooves.test.EventCursor
import grooves.boot.jpa.domain.*
import grooves.boot.jpa.repositories.PatientHealthRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

import static com.github.rahulsom.grooves.EventApplyOutcome.CONTINUE

@Transactional
@Component
// tag::documented[]
class PatientHealthQuery extends PatientQuery<PatientHealth> {

    @Autowired PatientHealthRepository patientHealthRepository

    @Override
    protected PatientHealth getSnapshot(Patient patient, EventCursor cutoff) {
        def snapshots = cutoff.timestamp() == null ?
                patientHealthRepository.findAllByAggregateIdAndLastEventPositionLessThan(
                patient.id, cutoff.position()) :
                patientHealthRepository.findAllByAggregateIdAndLastEventTimestampLessThan(
                patient.id, cutoff.timestamp())
        def snapshot = snapshots.max { it.lastEventPosition }
        snapshot == null ? null : detachSnapshot(snapshot)
    }

    @Override
    protected PatientHealth emptySnapshot() {
        new PatientHealth()
    }

    @Override
    protected EventApplyOutcome applyEvent(PatientEvent event, PatientHealth snapshot) {
        switch (event) {
            case PatientCreated:
                if (snapshot.aggregate == event.aggregate) {
                    snapshot.name = event.name
                }
                break
            case ProcedurePerformed:
                snapshot.procedures << new Procedure(code: event.code, date: event.timestamp)
                break
            case PaymentMade:
                break
            default:
                throw new IllegalArgumentException("Unexpected event ${event.class.name}")
        }
        CONTINUE
    }

    // end::documented[]
    private PatientHealth detachSnapshot(PatientHealth snapshot) {
        def retval = new PatientHealth(
                lastEventPosition: snapshot.lastEventPosition,
                lastEventTimestamp: snapshot.lastEventTimestamp,
                deprecatedBy: snapshot.deprecatedBy,
                aggregate: snapshot.aggregate,
                processingErrors: snapshot.processingErrors,
                name: snapshot.name,
                procedures: [],
                deprecates: [],
        )
        snapshot.deprecates.each { retval.deprecates.add it }
        snapshot.procedures.each {
            retval.procedures.add(new Procedure(code: it.code, date: it.date))
        }
        retval
    }
}
