package grooves.example.javaee.domain;

import static rx.Observable.just;
import static rx.RxReactiveStreams.toPublisher;

import com.github.rahulsom.grooves.api.events.DeprecatedBy;
import java.util.Objects;
import javax.xml.bind.annotation.XmlTransient;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

@EqualsAndHashCode(callSuper = true)
@Data
public class PatientDeprecatedBy extends PatientEvent implements DeprecatedBy<Patient, Long, PatientEvent> {
    @XmlTransient
    private @Nullable PatientDeprecates converse;

    private final Patient deprecator;

    public PatientDeprecates getConverse() {
        return Objects.requireNonNull(converse, "Converse event has not been set");
    }

    @Override
    @NotNull
    @XmlTransient
    public Publisher<PatientDeprecates> getConverseObservable() {
        return toPublisher(just(getConverse()));
    }

    @NotNull
    @XmlTransient
    public Publisher<Patient> getDeprecatorObservable() {
        return toPublisher(just(deprecator));
    }

    @Override
    public String toString() {
        return String.format(
                "PatientDeprecatedBy{converse=%s, deprecator=%s}", getConverse().getId(), deprecator.getId());
    }
}
