package grooves.boot.kotlin.domain

import com.fasterxml.jackson.annotation.JsonFormat
import java.util.Date

class PatientHealth : PatientSnapshot {
    var id: String? = null
    override var lastEventPosition: Long = 0

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSZ")
    override var lastEventTimestamp: Date? = null
    override val deprecatesIds: MutableList<String> = mutableListOf()
    private var deprecator: Patient? = null
    override var aggregateId: String? = null

    var name: String? = null
    var procedures: MutableList<Procedure> = mutableListOf()

    fun getDeprecatedBy() = deprecator

    override fun toString() =
        "PatientAccount(id=$id, aggregate=$aggregateId, " +
            "lastEventPosition=$lastEventPosition, lastEventTimestamp=$lastEventTimestamp)"
}

class Procedure(
    var code: String? = null,
    @param:JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSZ")
    var date: Date? = null,
)