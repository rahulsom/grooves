package grooves.example.javaee.domain;

// tag::documented[]
import java.io.Serializable;
import lombok.Data;
import org.jspecify.annotations.Nullable;

@Data
public class Patient implements Serializable {
    private @Nullable Long id;
    private final String uniqueId;
}
// end::documented[]
