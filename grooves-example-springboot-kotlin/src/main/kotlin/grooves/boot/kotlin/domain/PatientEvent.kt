package grooves.boot.kotlin.domain

import com.fasterxml.jackson.annotation.JsonFormat
import com.fasterxml.jackson.annotation.JsonIgnore
import com.github.rahulsom.grooves.test.ExampleEvent
import grooves.boot.kotlin.BeansHolder
import grooves.boot.kotlin.repositories.PatientRepository
import org.reactivestreams.Publisher
import org.springframework.data.annotation.Id
import reactor.core.publisher.Mono
import reactor.core.publisher.Mono.empty
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.function.Supplier

// tag::patientEvent[]
sealed class PatientEvent : ExampleEvent<Patient> {
    @Id
    var id: String? = null

    var aggregateId: String? = null

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSZ")
    lateinit var timestamp: Date
    var position: Long = 0

    fun getType(): String = this.javaClass.simpleName

    @JsonIgnore
    fun getAggregateObservable(): Publisher<Patient> =
        aggregateId?.let {
            BeansHolder.context?.getBean(PatientRepository::class.java)?.findById(it)
        } ?: empty()

    var aggregate: Patient?
        @JsonIgnore
        get() = Mono.from(getAggregateObservable()).block()
        set(value) {
            aggregateId = value!!.id
        }
    // end::patientEvent[]

    override fun initialize(
        owner: Patient,
        positionSupplier: Supplier<Long>,
        timestampSupplier: Supplier<Date>,
    ) {
        aggregate = owner
        if (position == 0L) {
            position = positionSupplier.get()
        }
        timestamp = timestampSupplier.get()
    }

    fun getTs(): String = SimpleDateFormat("yyyy-MM-dd").format(timestamp)

    // tag::reverted[]
    data class Reverted(
        val revertedEventId: String,
    ) : PatientEvent() {
        fun getAudit(): String = "$id - Revert $revertedEventId"

        // end::reverted[]
        override fun toString() = "[${getTs()}] #$position: ${getAudit()}"
        // tag::reverted[]
    }
    // end::reverted[]

    data class PatientDeprecates(
        val deprecated: Patient,
    ) : PatientEvent() {
        var converseId: String? = null

        fun getAudit(): String = "$id - Deprecates $deprecated"

        override fun toString() = "[${getTs()}] #$position: ${getAudit()}"
    }

    data class PatientDeprecatedBy(
        val deprecator: Patient,
        val converseId: String,
    ) : PatientEvent() {
        fun getAudit(): String = "$id - Deprecated by $deprecator"

        override fun toString() = "[${getTs()}] #$position: ${getAudit()}"
    }

    // tag::created[]
    sealed class Applicable : PatientEvent() {
        data class Created(
            val name: String,
        ) : Applicable() {
            fun getAudit(): String = "$id - Created '$name'"

            // end::created[]
            override fun toString() = "[${getTs()}] #$position: ${getAudit()}"
            // tag::created[]
        }
        // end::created[]

        data class ProcedurePerformed(
            val code: String,
            val cost: BigDecimal,
        ) : Applicable() {
            fun getAudit(): String = "$id - Performed '$code' for $cost"

            override fun toString() = "[${getTs()}] #$position: ${getAudit()}"
        }

        data class PaymentMade(
            val amount: BigDecimal,
        ) : Applicable() {
            fun getAudit(): String = "$id - Paid $amount"

            override fun toString() = "[${getTs()}] #$position: ${getAudit()}"
        }
        // tag::created[]
    }
    // end::created[]
    // tag::patientEvent[]
}
// end::patientEvent[]