package grooves.boot.jpa.domain

import com.github.rahulsom.grooves.test.ExampleEvent
import groovy.transform.EqualsAndHashCode

import jakarta.persistence.Column
import jakarta.persistence.DiscriminatorColumn
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Inheritance
import jakarta.persistence.InheritanceType
import jakarta.persistence.ManyToOne

import java.util.function.Supplier

@Entity
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = 'eventType')
@SuppressWarnings(['AbstractClassWithoutAbstractMethod'])
@EqualsAndHashCode(includes = ['aggregate', 'position'])
class ZipcodeEvent implements ExampleEvent<Zipcode> {
    @GeneratedValue @Id Long id
    @Column(nullable = false) Date timestamp
    @Column(nullable = false) long position
    @ManyToOne Zipcode aggregate

    @Override
    void initialize(Zipcode owner, Supplier<Long> positionSupplier, Supplier<Date> timestampSupplier) {
        aggregate = owner
        if (position == 0) {
            position = positionSupplier.get()
        }
        timestamp = timestampSupplier.get()
    }
}

@Entity
class ZipcodeCreated extends ZipcodeEvent {
    String name

    @Override String toString() {
        "${aggregate} was created"
    }
}

@Entity
// tag::joins[]
class ZipcodeGotPatient extends ZipcodeEvent {
    @ManyToOne Patient patient
    // end::joins[]
    @Override String toString() {
        "${aggregate} got ${patient}"
    }
    // tag::joins[]
}
// end::joins[]

@Entity
// tag::joins[]
class ZipcodeLostPatient extends ZipcodeEvent {
    @ManyToOne Patient patient
    // end::joins[]

    @Override String toString() {
        "${aggregate} lost ${patient}"
    }
    // tag::joins[]
}
// end::joins[]
