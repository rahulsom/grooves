package grooves.example.javaee.domain;

import static rx.Observable.empty;
import static rx.Observable.just;
import static rx.RxReactiveStreams.toPublisher;

import com.github.rahulsom.grooves.api.events.BaseEvent;
import com.github.rahulsom.grooves.api.events.RevertEvent;
import java.util.Date;
import java.util.Objects;
import javax.xml.bind.annotation.XmlTransient;
import lombok.Data;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

// tag::documented[]
@Data
public abstract class PatientEvent implements BaseEvent<Patient, Long, PatientEvent> { // <1>
    private @Nullable Patient aggregate;
    private @Nullable Long id;
    private @Nullable RevertEvent<Patient, Long, PatientEvent> revertedBy; // <2>
    private @Nullable Date timestamp; // <3>
    private long position; // <4>

    // end::documented[]

    @Override
    public Date getTimestamp() {
        return Objects.requireNonNull(timestamp, "Event timestamp has not been set");
    }

    @XmlTransient
    // tag::documented[]
    @Override
    @NotNull
    public Publisher<Patient> getAggregateObservable() { // <5>
        return toPublisher(aggregate != null ? just(aggregate) : empty());
    }
}
// end::documented[]
