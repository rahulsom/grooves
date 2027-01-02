package grooves.example.javaee.domain;

import static io.reactivex.rxjava3.core.Flowable.empty;
import static io.reactivex.rxjava3.core.Flowable.just;

import com.github.rahulsom.grooves.test.ExampleEvent;
import java.util.Date;
import java.util.Objects;
import java.util.function.Supplier;
import javax.xml.bind.annotation.XmlTransient;
import lombok.Data;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

// tag::documented[]
@Data
public abstract class PatientEvent implements ExampleEvent<Patient> {
    private @Nullable Patient aggregate;
    private @Nullable Long id;
    private @Nullable Date timestamp;
    private long position;

    // end::documented[]

    @Override
    public void initialize(Patient owner, Supplier<Long> positionSupplier, Supplier<Date> timestampSupplier) {
        aggregate = owner;
        if (position == 0) {
            position = positionSupplier.get();
        }
        timestamp = timestampSupplier.get();
    }

    public Date getTimestamp() {
        return Objects.requireNonNull(timestamp, "Event timestamp has not been set");
    }

    @XmlTransient
    // tag::documented[]
    public Publisher<Patient> getAggregateObservable() {
        return aggregate != null ? just(aggregate) : empty();
    }
}
// end::documented[]
