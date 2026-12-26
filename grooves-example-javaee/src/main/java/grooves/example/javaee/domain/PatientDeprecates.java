package grooves.example.javaee.domain;

import static io.reactivex.rxjava3.core.Flowable.just;

import com.github.rahulsom.grooves.api.events.Deprecates;
import javax.xml.bind.annotation.XmlTransient;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.reactivestreams.Publisher;

@EqualsAndHashCode(callSuper = true)
@Data
public class PatientDeprecates extends PatientEvent implements Deprecates<Patient, Long, PatientEvent> {
    @XmlTransient
    private final PatientDeprecatedBy converse;

    private final Patient deprecated;

    @Override
    @XmlTransient
    public Publisher<PatientDeprecatedBy> getConverseObservable() {
        return just(converse);
    }

    @Override
    @XmlTransient
    public Publisher<Patient> getDeprecatedObservable() {
        return just(deprecated);
    }

    @Override
    public String toString() {
        return String.format("PatientDeprecates{converse=%d, deprecated=%d}", converse.getId(), deprecated.getId());
    }
}
