package grooves.example.javaee.queries;

import static com.github.rahulsom.grooves.EventApplyOutcome.CONTINUE;

import com.github.rahulsom.grooves.EventApplyOutcome;
import grooves.example.javaee.Database;
import grooves.example.javaee.domain.Patient;
import grooves.example.javaee.domain.PatientAccount;
import grooves.example.javaee.domain.PatientCreated;
import grooves.example.javaee.domain.PatientEvent;
import grooves.example.javaee.domain.PaymentMade;
import grooves.example.javaee.domain.ProcedurePerformed;
import java.math.BigDecimal;
import javax.inject.Inject;
import lombok.Getter;

// tag::documented[]
@Getter
public class PatientAccountQuery implements CustomQuerySupport<PatientAccount> {

    @Inject
    private Database database;

    @Override
    public Class<PatientAccount> getSnapshotClass() {
        return PatientAccount.class;
    }

    @Override
    public PatientAccount createEmptySnapshot() {
        return new PatientAccount();
    }

    @Override
    public void addToDeprecates(PatientAccount snapshot, Patient deprecatedAggregate) {
        snapshot.getDeprecates().add(deprecatedAggregate);
    }

    // end::documented[]

    // tag::account-events[]
    @Override
    public EventApplyOutcome applyEvent(PatientEvent event, PatientAccount snapshot) {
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
    public EventApplyOutcome applyPatientCreated(PatientCreated event, PatientAccount snapshot) {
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
    public EventApplyOutcome applyProcedurePerformed(ProcedurePerformed event, PatientAccount snapshot) {
        final double cost = event.getCost().doubleValue();
        final double originalBalance = snapshot.getBalance().doubleValue();

        snapshot.setBalance(BigDecimal.valueOf(originalBalance + cost));

        return CONTINUE;
    }

    /**
     * Applies Payment made.
     * @param event the event.
     * @param snapshot The snapshot.
     * @return the result of apply
     */
    public EventApplyOutcome applyPaymentMade(PaymentMade event, PatientAccount snapshot) {

        final double amount = event.getAmount().doubleValue();
        final double originalBalance = snapshot.getBalance().doubleValue();
        final double originalMoneyMade = snapshot.getMoneyMade().doubleValue();

        snapshot.setBalance(BigDecimal.valueOf(originalBalance - amount));
        snapshot.setMoneyMade(BigDecimal.valueOf(originalMoneyMade + amount));

        return CONTINUE;
    }
    // end::account-events[]
}
