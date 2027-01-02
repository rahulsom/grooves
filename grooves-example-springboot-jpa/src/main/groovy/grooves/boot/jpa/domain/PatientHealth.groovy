package grooves.boot.jpa.domain

import com.fasterxml.jackson.annotation.JsonFormat
import groovy.transform.ToString

import jakarta.persistence.*

/**
 * Domain Model for Patient Health
 *
 * @author Rahul Somasunderam
 */
@Entity
@ToString(includeSuperProperties = true, includeNames = true, includePackage = false)
class PatientHealth {

    @GeneratedValue @Id Long id

    @Column(nullable = false) long lastEventPosition

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSZ")
    @Column(nullable = false) Date lastEventTimestamp

    @OneToOne Patient deprecatedBy
    @OneToMany @JoinTable(name = 'PatientHealthDeprecates') Set<Patient> deprecates = [] as Set
    @ManyToOne Patient aggregate
    @OneToMany(cascade = CascadeType.ALL) List<Procedure> procedures = []
    String name

    int processingErrors = 0
}
