package grooves.example.javaee.domain;

import static io.reactivex.rxjava3.core.Flowable.empty;
import static io.reactivex.rxjava3.core.Flowable.fromIterable;
import static io.reactivex.rxjava3.core.Flowable.just;

import com.github.rahulsom.grooves.api.snapshots.Snapshot;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import javax.xml.bind.annotation.XmlTransient;
import lombok.Data;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

// tag::documented[]
@Data
public class PatientAccount
        implements Snapshot<Patient, Long, Long, PatientEvent>, // <1>
                Serializable {
    private @Nullable Long id;
    private @Nullable Patient aggregate;
    private @Nullable Patient deprecatedBy;
    private List<Patient> deprecates = new ArrayList<>();
    private long lastEventPosition; // <2>
    private @Nullable Date lastEventTimestamp; // <3>

    private @Nullable String name;
    private BigDecimal balance = new BigDecimal(0);
    private BigDecimal moneyMade = new BigDecimal(0);

    // end::documented[]

    @Override
    @XmlTransient
    // tag::documented[]
    public Publisher<Patient> getAggregateObservable() { // <4>
        return aggregate != null ? just(aggregate) : empty();
    }

    // end::documented[]
    @Override
    @XmlTransient
    // tag::documented[]
    public Publisher<Patient> getDeprecatedByObservable() { // <5>
        return deprecatedBy != null ? just(deprecatedBy) : empty();
    }

    // end::documented[]
    @Override
    @XmlTransient
    // tag::documented[]
    public Publisher<Patient> getDeprecatesObservable() { // <6>
        return fromIterable(deprecates);
    }
    // end::documented[]

    @Override
    public String toString() {
        return String.format(
                "PatientAccount{id=%d, aggregate=%s, lastEventPosition=%d, lastEventTimestamp=%s}",
                id, aggregate, lastEventPosition, lastEventTimestamp);
    }

    // tag::documented[]
}
// end::documented[]
