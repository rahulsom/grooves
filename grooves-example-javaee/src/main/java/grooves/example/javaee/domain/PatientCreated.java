package grooves.example.javaee.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;

// tag::documented[]
@Data
@EqualsAndHashCode(callSuper = true)
public class PatientCreated extends PatientEvent {
    private final String name;
}
// end::documented[]
