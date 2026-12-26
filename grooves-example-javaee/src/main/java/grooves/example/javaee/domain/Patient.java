package grooves.example.javaee.domain;

// tag::documented[]
import com.github.rahulsom.grooves.java.Aggregate;
import java.io.Serializable;
import lombok.Data;
import org.jspecify.annotations.Nullable;

@Data
@Aggregate // <1>
public class Patient implements Serializable {
    private @Nullable Long id;
    private final String uniqueId;
}
// end::documented[]
