package grooves.boot.kotlin.domain

import com.fasterxml.jackson.annotation.JsonFormat
import com.fasterxml.jackson.annotation.JsonIgnore
import com.github.rahulsom.grooves.api.events.BaseEvent
import com.github.rahulsom.grooves.api.events.DeprecatedBy
import com.github.rahulsom.grooves.api.events.Deprecates
import com.github.rahulsom.grooves.api.events.RevertEvent
import grooves.boot.kotlin.BeansHolder
import grooves.boot.kotlin.repositories.PatientEventRepository
import grooves.boot.kotlin.repositories.PatientRepository
import org.reactivestreams.Publisher
import org.springframework.data.annotation.Id
import org.springframework.data.annotation.Transient
import reactor.core.publisher.Mono
import reactor.core.publisher.Mono.empty
import reactor.core.publisher.Mono.just
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date

// tag::patientEvent[]
sealed class PatientEvent : BaseEvent<Patient, String, PatientEvent> { // <1><2>

    @Id
    override var id: String? = null

    var aggregateId: String? = null

    @Transient
    override var revertedBy: RevertEvent<Patient, String, PatientEvent>? = null // <3>

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSZ")
    override lateinit var timestamp: Date // <4>
    override var position: Long = 0 // <5>

    fun getType(): String = this.javaClass.simpleName

    @JsonIgnore
    override fun getAggregateObservable(): Publisher<Patient> =
        // <6>
        aggregateId?.let {
            BeansHolder.context?.getBean(PatientRepository::class.java)?.findById(it)
        } ?: empty()

    override var aggregate: Patient?
        @JsonIgnore
        get() = Mono.from(getAggregateObservable()).block()
        set(value) {
            aggregateId = value!!.id
        }
    // end::patientEvent[]

    fun getTs(): String = SimpleDateFormat("yyyy-MM-dd").format(timestamp)

    // tag::reverted[]
    data class Reverted(
        override val revertedEventId: String,
    ) : // <1>
        PatientEvent(),
        // <2>
        RevertEvent<Patient, String, PatientEvent> { // <3>
        fun getAudit(): String = "$id - Revert $revertedEventId"

        // end::reverted[]
        override fun toString() = "[${getTs()}] #$position: ${getAudit()}"
        // tag::reverted[]
    }
    // end::reverted[]

    data class PatientDeprecates(
        val deprecated: Patient,
    ) : PatientEvent(),
        Deprecates<Patient, String, PatientEvent> {
        var converseId: String? = null

        @JsonIgnore
        override fun getConverseObservable(): Publisher<PatientDeprecatedBy> =
            converseId?.let {
                val patientEventRepository =
                    BeansHolder.context?.getBean("patientEventRepository") as PatientEventRepository?
                patientEventRepository
                    ?.findById(it)
                    ?.map { event -> event as PatientDeprecatedBy } ?: empty()
            } ?: empty()

        @JsonIgnore
        override fun getDeprecatedObservable(): Publisher<Patient> = just(deprecated)

        fun getAudit(): String = "$id - Deprecates $deprecated"

        override fun toString() = "[${getTs()}] #$position: ${getAudit()}"
    }

    data class PatientDeprecatedBy(
        val deprecator: Patient,
        val converseId: String,
    ) : PatientEvent(),
        DeprecatedBy<Patient, String, PatientEvent> {
        @JsonIgnore
        override fun getConverseObservable(): Publisher<PatientDeprecates> {
            val patientEventRepository =
                BeansHolder.context?.getBean("patientEventRepository") as PatientEventRepository?
            return patientEventRepository
                ?.findById(converseId)
                ?.map { it as PatientDeprecates } ?: empty()
        }

        @JsonIgnore
        override fun getDeprecatorObservable(): Publisher<Patient> = just(deprecator)

        fun getAudit(): String = "$id - Deprecated by $deprecator"

        override fun toString() = "[${getTs()}] #$position: ${getAudit()}"
    }

    // tag::created[]
    sealed class Applicable : PatientEvent() { // <1>
        data class Created(
            val name: String,
        ) : Applicable() { // <2>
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