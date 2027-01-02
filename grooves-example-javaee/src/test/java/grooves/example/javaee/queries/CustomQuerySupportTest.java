package grooves.example.javaee.queries;

import static io.reactivex.rxjava3.core.Flowable.error;
import static io.reactivex.rxjava3.core.Flowable.fromPublisher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.rahulsom.grooves.test.EventCursor;
import grooves.example.javaee.Database;
import grooves.example.javaee.domain.Patient;
import grooves.example.javaee.domain.PatientAccount;
import grooves.example.javaee.domain.PatientDeprecatedBy;
import grooves.example.javaee.domain.PatientDeprecates;
import grooves.example.javaee.domain.PatientEvent;
import grooves.example.javaee.domain.PatientHealth;
import grooves.example.javaee.domain.ProcedurePerformed;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Date;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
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
        var result = query.getSnapshot(patient, EventCursor.atDate(cutoff));

        assertThat(result).isNull();
    }

    @Test
    void returnsEligibleSnapshotWithoutTimestampCutoff() {
        var snapshot = new PatientHealth();
        snapshot.setAggregate(patient);
        snapshot.setLastEventTimestamp(Date.from(Instant.parse("2016-01-02T00:00:00Z")));
        snapshotStore.addSnapshot(snapshot);

        var earlierCutoff = Date.from(Instant.parse("2016-01-01T00:00:00Z"));
        var bounded = query.getSnapshot(patient, EventCursor.atDate(earlierCutoff));
        var unbounded = query.getSnapshot(patient, EventCursor.atDate(new Date(Long.MAX_VALUE)));

        assertThat(bounded).isNull();
        assertThat(unbounded).isEqualTo(snapshot);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mergeRestartKeepsTheCursorAtTheHistoryItReplayed(boolean idlessConverse) {
        var store = new Database();
        var target = new Patient("target");
        var source = new Patient("source");
        var converse = new PatientDeprecatedBy(target);
        var merge = new PatientDeprecates(converse, source);
        converse.setConverse(merge);
        store.addEvent(at(new ProcedurePerformed("source procedure", BigDecimal.TEN), source, 1, 1));
        store.addEvent(at(converse, source, 2, 2));
        if (idlessConverse) {
            converse.setId(null);
        }
        store.addEvent(at(merge, target, 1, 3));

        var accountQuery = new PatientAccountQuery() {
            @Override
            public Database getDatabase() {
                return store;
            }

            @Override
            public Stream<PatientEvent> findEventsBefore(PatientEvent event) {
                store.addEvent(at(new ProcedurePerformed("late procedure", BigDecimal.ONE), target, 2, 4));
                return super.findEventsBefore(event);
            }
        };

        var merged = accountQuery.computeSnapshot(target, Long.MAX_VALUE);
        assertThat(merged.getLastEventPosition()).isEqualTo(1L);
        assertThat(merged.getBalance()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(merged.getDeprecatedBy()).isNull();
        store.addSnapshot(merged);

        var updated = accountQuery.computeSnapshot(target, Long.MAX_VALUE);
        assertThat(updated.getLastEventPosition()).isEqualTo(2L);
        assertThat(updated.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(11));
    }

    @Test
    void stoppedReplayKeepsTheCursorAtTheLastAppliedEvent() {
        var store = new Database();
        store.addEvent(at(new ProcedurePerformed("first procedure", BigDecimal.ONE), patient, 1, 1));
        store.addEvent(at(new ProcedurePerformed("second procedure", BigDecimal.TEN), patient, 2, 2));
        var accountQuery = new PatientAccountQuery() {
            @Override
            public Database getDatabase() {
                return store;
            }

            @Override
            public boolean shouldEventsBeApplied(PatientAccount snapshot) {
                return snapshot.getBalance().signum() == 0;
            }
        };

        var result = accountQuery.computeSnapshot(patient, Long.MAX_VALUE);
        assertThat(result.getBalance()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(result.getLastEventPosition()).isEqualTo(1L);
        assertThat(result.getLastEventTimestamp()).isEqualTo(new Date(1));
    }

    private enum MergeLookup {
        ORIGIN,
        CONVERSE,
        DEPRECATED_AGGREGATE
    }

    @ParameterizedTest
    @EnumSource(MergeLookup.class)
    void propagatesLookupFailureAfterAValue(MergeLookup failedLookup) {
        var failure = new IllegalStateException("Lookup failed: " + failedLookup);
        var store = new Database();
        var target = new Patient("target");
        var source = new Patient("source");
        var converse = new PatientDeprecatedBy(target);
        var merge = new PatientDeprecates(converse, source) {
            @Override
            public Publisher<PatientDeprecatedBy> getConverseObservable() {
                var lookup = super.getConverseObservable();
                return failedLookup == MergeLookup.CONVERSE
                        ? fromPublisher(lookup).concatWith(error(failure))
                        : lookup;
            }

            @Override
            public Publisher<Patient> getDeprecatedObservable() {
                var lookup = super.getDeprecatedObservable();
                return failedLookup == MergeLookup.DEPRECATED_AGGREGATE
                        ? fromPublisher(lookup).concatWith(error(failure))
                        : lookup;
            }
        };
        converse.setConverse(merge);
        store.addEvent(at(converse, source, 1, 1));
        store.addEvent(at(merge, target, 1, 2));

        var accountQuery = new PatientAccountQuery() {
            @Override
            public Database getDatabase() {
                return store;
            }

            @Override
            public Stream<PatientEvent> getEvents(
                    Patient aggregate, @Nullable EventCursor at, PatientAccount snapshot) {
                var events = super.getEvents(aggregate, at, snapshot);
                return failedLookup == MergeLookup.ORIGIN
                        ? Stream.concat(
                                events,
                                Stream.<PatientEvent>generate(() -> {
                                            throw failure;
                                        })
                                        .limit(1))
                        : events;
            }
        };

        assertThatThrownBy(() -> accountQuery.computeSnapshot(target, Long.MAX_VALUE))
                .isSameAs(failure);
    }

    private static PatientEvent at(PatientEvent event, Patient aggregate, long position, long id) {
        event.setAggregate(aggregate);
        event.setPosition(position);
        event.setId(id);
        event.setTimestamp(new Date(id));
        return event;
    }
}
