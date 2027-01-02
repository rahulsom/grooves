package grooves.boot.jpa.domain

import com.fasterxml.jackson.annotation.JsonFormat
import groovy.transform.ToString

import jakarta.persistence.*

/**
 * Domain Model for Account information of a Patient
 *
 * @author Rahul Somasunderam
 */
@Entity
@ToString(includeSuperProperties = true, includeNames = true, includePackage = false)
@SuppressWarnings(['DuplicateNumberLiteral'])
// tag::documented[]
class PatientAccount {

    @GeneratedValue @Id Long id

    @Column(nullable = false) long lastEventPosition

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSZ")
    @Column(nullable = false) Date lastEventTimestamp

    @OneToOne Patient deprecatedBy
    @OneToMany @JoinTable(name = 'PatientAccountDeprecates') Set<Patient> deprecates = [] as Set
    @ManyToOne Patient aggregate

    @Column(nullable = false) BigDecimal balance = 0.0
    @Column(nullable = false) BigDecimal moneyMade = 0.0
    @Column(nullable = false) String name

    int processingErrors = 0
}
// end::documented[]
