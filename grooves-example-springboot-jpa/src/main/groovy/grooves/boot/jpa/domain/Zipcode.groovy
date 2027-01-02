package grooves.boot.jpa.domain

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import groovy.transform.EqualsAndHashCode
import groovy.transform.ToString

import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint

@SuppressWarnings(['DuplicateStringLiteral'])
@Entity
@Table(uniqueConstraints = [
    @UniqueConstraint(name = 'UK_ZIPCODE_UNIQUEID', columnNames = ['uniqueId']),
])
@ToString(includeSuperProperties = true, includeNames = true, includePackage = false)
@JsonIgnoreProperties(['hibernateLazyInitializer', 'handler'])
@EqualsAndHashCode(includes = ['uniqueId'])
class Zipcode {
    @Id Long id
    String uniqueId

    @Override
    String toString() {
        "Zipcode($id, $uniqueId)"
    }
}
