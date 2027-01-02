package grooves.example.javaee.domain;

import java.io.Serializable;
import java.util.Date;
import org.jspecify.annotations.Nullable;

/** Fields shared by the in-memory patient snapshots. */
public interface PatientSnapshot extends Serializable {
    void setId(Long id);

    @Nullable
    Patient getAggregate();

    void setAggregate(Patient aggregate);

    long getLastEventPosition();

    void setLastEventPosition(long position);

    @Nullable
    Date getLastEventTimestamp();

    void setLastEventTimestamp(@Nullable Date timestamp);
}
