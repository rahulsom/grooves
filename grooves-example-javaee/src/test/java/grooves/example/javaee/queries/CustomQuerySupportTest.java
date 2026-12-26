package grooves.example.javaee.queries;

import static io.reactivex.rxjava3.core.Flowable.fromPublisher;
import static org.assertj.core.api.Assertions.assertThat;

import grooves.example.javaee.Database;
import grooves.example.javaee.domain.Patient;
import grooves.example.javaee.domain.PatientDeprecatedBy;
import grooves.example.javaee.domain.PatientDeprecates;
import grooves.example.javaee.domain.PatientEvent;
import grooves.example.javaee.domain.PatientHealth;
import grooves.example.javaee.domain.ProcedurePerformed;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.reactivestreams.Publisher;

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

    @Test
    void mergeRestartKeepsTheCursorAtTheHistoryItReplayed() {
        var store = new Database();
        var target = new Patient("target");
        var source = new Patient("source");
        var converse = new PatientDeprecatedBy(target);
        var merge = new PatientDeprecates(converse, source);
        converse.setConverse(merge);
        store.addEvent(at(new ProcedurePerformed("source procedure", BigDecimal.TEN), source, 1, 1));
        store.addEvent(at(converse, source, 2, 2));
        store.addEvent(at(merge, target, 1, 3));

        var accountQuery = new PatientAccountQuery() {
            @Override
            public Database getDatabase() {
                return store;
            }

            @Override
            public Publisher<PatientEvent> findEventsBefore(PatientEvent event) {
                store.addEvent(at(new ProcedurePerformed("late procedure", BigDecimal.ONE), target, 2, 4));
                return super.findEventsBefore(event);
            }
        };

        var merged = fromPublisher(accountQuery.computeSnapshot(target, Long.MAX_VALUE))
                .blockingFirst();
        assertThat(merged.getLastEventPosition()).isEqualTo(1L);
        assertThat(merged.getBalance()).isEqualByComparingTo(BigDecimal.TEN);
        store.addSnapshot(merged);

        var updated = fromPublisher(accountQuery.computeSnapshot(target, Long.MAX_VALUE))
                .blockingFirst();
        assertThat(updated.getLastEventPosition()).isEqualTo(2L);
        assertThat(updated.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(11));
    }

    private static PatientEvent at(PatientEvent event, Patient aggregate, long position, long id) {
        event.setAggregate(aggregate);
        event.setPosition(position);
        event.setId(id);
        event.setTimestamp(new Date(id));
        return event;
    }
}
