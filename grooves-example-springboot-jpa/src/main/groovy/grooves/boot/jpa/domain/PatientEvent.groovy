package grooves.boot.jpa.domain

import com.github.rahulsom.grooves.test.ExampleEvent
import groovy.transform.EqualsAndHashCode
import groovy.transform.ToString

import jakarta.persistence.*

import java.util.function.Supplier

/**
 * Domain Model for Patient Event
 *
 * @author Rahul Somasunderam
 */
// tag::abstract[]
@Entity
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = 'eventType')
@SuppressWarnings(['AbstractClassWithoutAbstractMethod'])
abstract class PatientEvent implements ExampleEvent<Patient> {

    @GeneratedValue @Id Long id
    @Column(nullable = false) Date timestamp
    @Column(nullable = false) long position
    @ManyToOne Patient aggregate

    @Override
    void initialize(Patient owner, Supplier<Long> positionSupplier, Supplier<Date> timestampSupplier) {
        aggregate = owner
        if (position == 0) {
            position = positionSupplier.get()
        }
        timestamp = timestampSupplier.get()
    }
}
// end::abstract[]

@ToString(includeSuperProperties = true, includeNames = true, includePackage = false)
// tag::created[]
@Entity
class PatientCreated extends PatientEvent {
    String name

    @Override String toString() {
        "PatientCreated(name=$name)"
    }
}
// end::created[]

@ToString(includeSuperProperties = true, includeNames = true, includePackage = false)
@Entity
class ProcedurePerformed extends PatientEvent {
    String code
    BigDecimal cost

    @Override String toString() {
        "ProcedurePerformed(code=$code, cost=$cost)"
    }
}

@ToString(includeSuperProperties = true, includeNames = true, includePackage = false)
@Entity
class PaymentMade extends PatientEvent {
    BigDecimal amount

    @Override String toString() {
        "PaymentMade(amount=$amount)"
    }
}

@ToString(includeSuperProperties = true, includeNames = true, includePackage = false)
// tag::reverted[]
@Entity
class PatientEventReverted extends PatientEvent {
    Long revertedEventId

    @Override String toString() {
        "PatientEventReverted(revertedEventId=$revertedEventId)"
    }
}
// end::reverted[]

@Entity
class PatientDeprecatedBy extends PatientEvent {
    @OneToOne PatientDeprecates converse
    @OneToOne Patient deprecator

    @Override String toString() {
        "PatientDeprecatedBy(deprecator=$deprecator)"
    }
}

@Entity
class PatientDeprecates extends PatientEvent {
    @OneToOne PatientDeprecatedBy converse
    @OneToOne Patient deprecated

    @Override String toString() {
        "PatientDeprecates(deprecated=$deprecated)"
    }
}

@Entity
@EqualsAndHashCode
class PatientAddedToZipcode extends PatientEvent {

    @ManyToOne Zipcode zipcode

    @Override String toString() {
        "<${aggregate.uniqueId}> ${timestamp} sent to zipcode ${zipcode.uniqueId}"
    }
}

@Entity
@EqualsAndHashCode
class PatientRemovedFromZipcode extends PatientEvent {

    @ManyToOne Zipcode zipcode

    @Override String toString() {
        "<${aggregate.uniqueId}> ${timestamp} removed from zipcode ${zipcode.uniqueId}"
    }
}
