package grooves.boot.kotlin.domain

import com.fasterxml.jackson.annotation.JsonFormat
import java.math.BigDecimal
import java.util.Date

// tag::documented[]
class PatientAccount : PatientSnapshot {
    var id: String? = null
    override var lastEventPosition: Long = 0

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSZ")
    override var lastEventTimestamp: Date? = null
    override val deprecatesIds: MutableList<String> = mutableListOf()
    private var deprecator: Patient? = null
    override var aggregateId: String? = null

    var name: String? = null
    var balance: BigDecimal = BigDecimal.ZERO
    var moneyMade: BigDecimal = BigDecimal.ZERO

    fun getDeprecatedBy() = deprecator

    override fun toString(): String =
        "PatientAccount(id=$id, aggregate=$aggregateId, " +
            "lastEventPosition=$lastEventPosition, lastEventTimestamp=$lastEventTimestamp)"
}
// end::documented[]