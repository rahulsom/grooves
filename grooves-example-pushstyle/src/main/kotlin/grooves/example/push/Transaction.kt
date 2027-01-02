package grooves.example.push

import java.util.Date

sealed class Transaction(
    open val id: String,
    open var aggregate: Account?,
    open var timestamp: Date,
    open var position: Long,
) {
    data class Deposit(
        override val id: String,
        override var aggregate: Account?,
        override var timestamp: Date,
        override var position: Long,
        val atmId: String,
        val amount: Long,
    ) : Transaction(id, aggregate, timestamp, position)

    data class Withdraw(
        override val id: String,
        override var aggregate: Account?,
        override var timestamp: Date,
        override var position: Long,
        val atmId: String,
        val amount: Long,
    ) : Transaction(id, aggregate, timestamp, position)
}