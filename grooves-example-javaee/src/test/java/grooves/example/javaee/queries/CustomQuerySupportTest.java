package grooves.example.javaee.queries;

import static io.reactivex.rxjava3.core.Flowable.fromPublisher;
import static org.assertj.core.api.Assertions.assertThat;

import grooves.example.javaee.Database;
import grooves.example.javaee.domain.Patient;
import grooves.example.javaee.domain.PatientHealth;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;

class CustomQuerySupportTest {
    private final Database snapshotStore = new Database();
    private final PatientHealthQuery query = new PatientHealthQuery() {
        @Override
        public Database getDatabase() {
            return snapshotStore;
        }
    };
    private final Patient patient = new Patient("42");

    @Test
    void skipsStoredSnapshotWithoutLastEventTimestamp() {
        var snapshot = new PatientHealth();
        snapshot.setAggregate(patient);
        snapshotStore.addSnapshot(snapshot);

        var cutoff = Date.from(Instant.parse("2016-01-02T00:00:00Z"));
        var snapshots =
                fromPublisher(query.getSnapshot(cutoff, patient)).toList().blockingGet();

        assertThat(snapshots).isEmpty();
    }

    @Test
    void returnsEligibleSnapshotWithoutTimestampCutoff() {
        var snapshot = new PatientHealth();
        snapshot.setAggregate(patient);
        snapshot.setLastEventTimestamp(Date.from(Instant.parse("2016-01-02T00:00:00Z")));
        snapshotStore.addSnapshot(snapshot);

        var earlierCutoff = Date.from(Instant.parse("2016-01-01T00:00:00Z"));
        var bounded = fromPublisher(query.getSnapshot(earlierCutoff, patient))
                .toList()
                .blockingGet();
        var unbounded = fromPublisher(query.getSnapshot(null, patient)).toList().blockingGet();

        assertThat(bounded).isEmpty();
        assertThat(unbounded).containsExactly(snapshot);
    }
}
