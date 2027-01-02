package grooves.example.javaee.domain;

import static io.reactivex.rxjava3.core.Flowable.empty;
import static io.reactivex.rxjava3.core.Flowable.fromIterable;
import static io.reactivex.rxjava3.core.Flowable.just;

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
public class PatientAccount implements PatientSnapshot {
    private @Nullable Long id;
    private @Nullable Patient aggregate;
    private @Nullable Patient deprecatedBy;
    private List<Patient> deprecates = new ArrayList<>();
    private long lastEventPosition;
    private @Nullable Date lastEventTimestamp;

    private @Nullable String name;
    private BigDecimal balance = new BigDecimal(0);
    private BigDecimal moneyMade = new BigDecimal(0);

    // end::documented[]

    @XmlTransient
    // tag::documented[]
    public Publisher<Patient> getAggregateObservable() {
        return aggregate != null ? just(aggregate) : empty();
    }

    // end::documented[]
    @XmlTransient
    // tag::documented[]
    public Publisher<Patient> getDeprecatedByObservable() {
        return deprecatedBy != null ? just(deprecatedBy) : empty();
    }

    // end::documented[]
    @XmlTransient
    // tag::documented[]
    public Publisher<Patient> getDeprecatesObservable() {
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
