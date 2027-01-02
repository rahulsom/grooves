package grooves.example.javaee.domain;

import java.math.BigDecimal;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class ProcedurePerformed extends PatientEvent {

    private final String code;
    private final BigDecimal cost;
}
