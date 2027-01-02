package grooves.example.push

import com.github.rahulsom.grooves.EventApplyOutcome.CONTINUE
import com.github.rahulsom.grooves.EventType
import com.github.rahulsom.grooves.GroovesQueryBuilder
import com.google.common.eventbus.Subscribe
import com.google.inject.Inject
import io.reactivex.rxjava3.core.Flowable.just
import io.reactivex.rxjava3.schedulers.Schedulers
import org.jooq.DSLContext
import org.slf4j.LoggerFactory

class EventService {
    @Inject
    lateinit var database: Database

    @Inject
    lateinit var dslContext: DSLContext

    private val log = LoggerFactory.getLogger(this.javaClass)

    // tag::documented[]
    private fun computeBalance(transaction: Transaction): Balance {
        val query =
            GroovesQueryBuilder
                .builder<Account, Long, Balance, Transaction, String>()
                .snapshotProvider { account, version ->
                    database.getBalance(account, version)?.let(::Balance)
                }.emptySnapshotProvider { account -> Balance().apply { aggregate = account } }
                .eventsProvider { _, _, balance ->
                    listOf(transaction).stream().filter { it.position > balance.lastEventPosition }
                }.eventClassifier { EventType.Normal }
                .eventIdProvider { it.id }
                .eventVersionProvider { it.position }
                .snapshotVersionSetter { balance, position -> balance.lastEventPosition = position }
                .revertedEventProvider { error("Transactions do not include reverts") }
                .deprecatedByProvider { error("Transactions do not include merges") }
                .deprecator { _, _ -> }
                .applyMoreEventsPredicate { true }
                .exceptionHandler { exception, _, _ -> throw exception }
                .eventHandler { event, balance ->
                    when (event) {
                        is Transaction.Deposit -> balance.balance += event.amount
                        is Transaction.Withdraw -> balance.balance -= event.amount
                    }
                    balance.lastEventTimestamp = event.timestamp
                    CONTINUE
                }.build()
                .toQuery()

        return query.computeSnapshot(requireNotNull(transaction.aggregate), transaction.position)
    }
    // end::documented[]

    @Suppress("unused")
    @Subscribe
    fun onTransaction(transaction: Transaction) {
        log.info("Received $transaction")
        just(mapOf("transaction" to transaction))
            .observeOn(ContextAwareScheduler)
            .doOnNext { ContextManager.set(it) }
            .map { computeBalance(transaction) }
            .observeOn(Schedulers.io())
            .blockingForEach { balance ->
                log.info("Saving $balance")
                dslContext.executeInsert(balance.toBalanceRecord())
            }
        log.info("End $transaction")
    }
}