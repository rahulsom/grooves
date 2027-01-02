package grooves.example.javaee.domain;

// tag::documented[]
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class PatientEventReverted extends PatientEvent {
    private final Long revertedEventId;
    // end::documented[]

    @Override
    public String toString() {
        return String.format("PatientEventReverted{revertedEventId=%d}", revertedEventId);
    }

    // tag::documented[]
}
// end::documented[]
