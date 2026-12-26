import com.github.rahulsom.grooves.api.EventApplyOutcome
import com.github.rahulsom.grooves.groovy.transformations.Query
import com.github.rahulsom.grooves.queries.QuerySupport
import groovy.transform.CompileStatic
import io.reactivex.rxjava3.core.Flowable
import org.jetbrains.annotations.NotNull
import org.reactivestreams.Publisher

import static com.github.rahulsom.grooves.api.EventApplyOutcome.CONTINUE
import static io.reactivex.rxjava3.core.Flowable.empty
import static io.reactivex.rxjava3.core.Flowable.just

@CompileStatic @Query(aggregate = Account, snapshot = Balance)
class ValidESQuery implements QuerySupport<Account, Long, Transaction, String, Balance> {
    Publisher<EventApplyOutcome> depositOutcome = just(CONTINUE)

    @NotNull @Override Balance createEmptySnapshot() {
        new Balance()
    }
    @NotNull @Override Publisher<Balance> getSnapshot(long maxPosition, @NotNull Account aggregate) {
        empty()
    }
    @NotNull @Override Publisher<Balance> getSnapshot(@NotNull Date maxTimestamp, @NotNull Account aggregate) {
        empty()
    }
    @NotNull @Override Publisher<Transaction> getUncomputedEvents(@NotNull Account aggregate, @NotNull Balance lastSnapshot, long version) {
        version >= 1 && lastSnapshot.lastEventPosition == 0 ?
                Flowable.<Transaction>just(new CashDeposit(aggregate: aggregate, id: 1L, position: 1L, timestamp: new Date(0))) :
                Flowable.<Transaction>empty()
    }
    @NotNull @Override Publisher<Transaction> getUncomputedEvents(@NotNull Account aggregate, @NotNull Balance lastSnapshot, @NotNull Date snapshotTime) {
        empty()
    }
    @NotNull @Override boolean shouldEventsBeApplied(@NotNull Balance snapshot) {
        true
    }
    @NotNull @Override void addToDeprecates(@NotNull Balance snapshot, @NotNull Account deprecatedAggregate) {}

    @NotNull @Override Publisher<EventApplyOutcome> onException(@NotNull Exception e, @NotNull Balance snapshot, @NotNull Transaction event) {
        just(CONTINUE)
    }

    @NotNull Publisher<EventApplyOutcome> applyCashDeposit(CashDeposit event, Balance snapshot) {
        depositOutcome
    }
    @NotNull Publisher<EventApplyOutcome> applyCashWithdrawal(CashWithdrawal event, Balance snapshot) {
        just(CONTINUE)
    }
}

def query = new ValidESQuery()
if (binding.hasVariable('depositOutcome')) {
    query.depositOutcome = binding.getVariable('depositOutcome') as Publisher<EventApplyOutcome>
}
query.computeSnapshot(new Account(), 1)