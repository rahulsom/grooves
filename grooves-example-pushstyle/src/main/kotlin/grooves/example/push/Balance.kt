package grooves.example.push

import grooves.example.pushstyle.tables.records.BalanceRecord
import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Date
import java.util.UUID

class Balance() {
    var id: String? = UUID.randomUUID().toString()
    internal var aggregate: Account? = null
    var lastEventTimestamp: Date? = Date()
    var lastEventPosition: Long = 0

    var balance: Long = 0

    constructor(
        id: String?,
        aggregate: Account?,
        balance: Long,
        lastEventPosition: Long,
        lastEventTimestamp: Date,
    ) : this() {
        this.id = id
        this.aggregate = aggregate
        this.balance = balance
        this.lastEventPosition = lastEventPosition
        this.lastEventTimestamp = lastEventTimestamp
    }

    constructor(balance: BalanceRecord) :
        this(
            balance.bId,
            Account(balance.bAccount),
            balance.balance,
            balance.bVersion,
            Date.from(balance.bTime.toInstant()),
        )

    fun toBalanceRecord(): BalanceRecord =
        BalanceRecord(
            id,
            lastEventPosition,
            OffsetDateTime.ofInstant(lastEventTimestamp?.toInstant(), ZoneId.systemDefault()),
            aggregate?.id,
            balance,
        )

    override fun toString(): String {
        val idPart = id?.substring(24)
        val aggPart = aggregate?.id
        val ts =
            lastEventTimestamp.let {
                SimpleDateFormat("HH:mm:ss,SSS").format(it)
            }
        return "Balance(id=$idPart, aggregate=$aggPart, lastEventTimestamp=$ts, " +
            "version=$lastEventPosition, balance=$balance)"
    }
}