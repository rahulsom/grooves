package grooves.example.javaee.queries;

import static com.github.rahulsom.grooves.EventApplyOutcome.CONTINUE;

import com.github.rahulsom.grooves.EventApplyOutcome;
import grooves.example.javaee.Database;
import grooves.example.javaee.domain.Patient;
import grooves.example.javaee.domain.PatientCreated;
import grooves.example.javaee.domain.PatientEvent;
import grooves.example.javaee.domain.PatientHealth;
import grooves.example.javaee.domain.PaymentMade;
import grooves.example.javaee.domain.ProcedurePerformed;
import javax.inject.Inject;
import lombok.Getter;

@Getter
public class PatientHealthQuery implements CustomQuerySupport<PatientHealth> {

    @Inject
    private Database database;

    @Override
    public Class<PatientHealth> getSnapshotClass() {
        return PatientHealth.class;
    }

    @Override
    public PatientHealth createEmptySnapshot() {
        return new PatientHealth();
    }

    @Override
    public void addToDeprecates(PatientHealth snapshot, Patient deprecatedAggregate) {
        snapshot.getDeprecates().add(deprecatedAggregate);
    }

    @Override
    public EventApplyOutcome applyEvent(PatientEvent event, PatientHealth snapshot) {
        return switch (event) {
            case PatientCreated created -> applyPatientCreated(created, snapshot);
            case ProcedurePerformed procedure -> applyProcedurePerformed(procedure, snapshot);
            case PaymentMade payment -> applyPaymentMade(payment, snapshot);
            default ->
                throw new IllegalArgumentException(
                        "Unexpected event " + event.getClass().getName());
        };
    }

    /**
     * Applies patient created.
     * @param event the event.
     * @param snapshot The snapshot.
     * @return the result of apply
     */
    public EventApplyOutcome applyPatientCreated(PatientCreated event, PatientHealth snapshot) {
        if (java.util.Objects.equals(snapshot.getAggregate(), event.getAggregate())) {
            snapshot.setName(event.getName());
        }
        return CONTINUE;
    }

    /**
     * Applies procedure performed.
     * @param event the event.
     * @param snapshot The snapshot.
     * @return the result of apply
     */
    public EventApplyOutcome applyProcedurePerformed(ProcedurePerformed event, PatientHealth snapshot) {
        snapshot.getProcedures().add(new PatientHealth.Procedure(event.getCode(), event.getTimestamp()));
        return CONTINUE;
    }

    /**
     * Applies Payment made.
     * @param event the event.
     * @param snapshot The snapshot.
     * @return the result of apply
     */
    public EventApplyOutcome applyPaymentMade(PaymentMade event, PatientHealth snapshot) {
        // Ignore payments
        return CONTINUE;
    }
}
