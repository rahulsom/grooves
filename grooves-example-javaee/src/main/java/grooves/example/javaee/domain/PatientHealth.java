package grooves.example.javaee.domain;

import static rx.Observable.empty;
import static rx.Observable.from;
import static rx.Observable.just;
import static rx.RxReactiveStreams.toPublisher;

import com.github.rahulsom.grooves.api.snapshots.Snapshot;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import javax.xml.bind.annotation.XmlTransient;
import lombok.Data;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

@Data
public class PatientHealth implements Snapshot<Patient, Long, Long, PatientEvent>, Serializable {
    /**
     * The procedures performed on this patient.
     */
    private List<Procedure> procedures = new ArrayList<>();

    private @Nullable Long id;
    /**
     * The patient corresponding to this snapshot.
     */
    private @Nullable Patient aggregate;
    /**
     * The patient that deprecated the patient of this snapshot.
     */
    private @Nullable Patient deprecatedBy;

    private List<Patient> deprecates = new ArrayList<>();
    /**
     * The position of the last event in the snapshot.
     */
    private long lastEventPosition;
    /**
     * The timestamp of the last event in the snapshot.
     */
    private @Nullable Date lastEventTimestamp;

    /**
     * The name of the patient.
     */
    private @Nullable String name;

    @NotNull
    @Override
    @XmlTransient
    public Publisher<Patient> getAggregateObservable() {
        return toPublisher(aggregate != null ? just(aggregate) : empty());
    }

    @NotNull
    @Override
    @XmlTransient
    public Publisher<Patient> getDeprecatedByObservable() {
        return toPublisher(deprecatedBy != null ? just(deprecatedBy) : empty());
    }

    @NotNull
    @Override
    @XmlTransient
    public Publisher<Patient> getDeprecatesObservable() {
        return toPublisher(from(deprecates));
    }

    @Override
    public String toString() {
        return String.format(
                "PatientHealth{id=%d, aggregate=%s, lastEventPosition=%d, lastEventTimestamp=%s}",
                id, aggregate, lastEventPosition, lastEventTimestamp);
    }

    @Data
    public static class Procedure implements Serializable {
        /**
         * The code for the procedure.
         */
        private final String code;
        /**
         * The date of the procedure.
         */
        private final Date date;
    }
}
