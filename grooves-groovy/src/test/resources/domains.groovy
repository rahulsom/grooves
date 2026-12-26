import com.github.rahulsom.grooves.api.events.BaseEvent
import com.github.rahulsom.grooves.api.events.RevertEvent
import com.github.rahulsom.grooves.api.snapshots.Snapshot
import com.github.rahulsom.grooves.groovy.transformations.Aggregate
import com.github.rahulsom.grooves.groovy.transformations.Event
import groovy.transform.CompileStatic
import org.reactivestreams.Publisher

import static io.reactivex.rxjava3.core.Flowable.*

@CompileStatic @Aggregate class Account {
    Long id
}

@CompileStatic abstract class Transaction implements BaseEvent<Account, Long, Transaction> {
    Account aggregate
    RevertEvent<Account, Long, Transaction> revertedBy
    Long id
    long position
    Date timestamp

    Publisher<Account> getAggregateObservable() {
        aggregate ? just(aggregate) : empty()
    }
}

@CompileStatic @Event(Account) class CashDeposit extends Transaction {}

@CompileStatic @Event(Account) class CashWithdrawal extends Transaction {}

@CompileStatic class Balance implements Snapshot<Account, String, Long, Transaction> {
    String id
    long lastEventPosition
    Date lastEventTimestamp
    Account aggregate, deprecatedBy
    Set<Account> deprecates

    @Override
    Publisher<Account> getAggregateObservable() {
        aggregate ? just(aggregate) : empty()
    }

    @Override Publisher<Account> getDeprecatedByObservable() {
        deprecatedBy ? just(deprecatedBy) : empty()
    }

    @Override
    Publisher<Account> getDeprecatesObservable() {
        fromIterable(deprecates.toList())
    }
}
