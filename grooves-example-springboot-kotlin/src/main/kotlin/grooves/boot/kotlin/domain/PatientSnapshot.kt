package grooves.boot.kotlin.domain

import java.util.Date

interface PatientSnapshot {
    var aggregateId: String?
    var lastEventPosition: Long
    var lastEventTimestamp: Date?
    val deprecatesIds: MutableList<String>
}