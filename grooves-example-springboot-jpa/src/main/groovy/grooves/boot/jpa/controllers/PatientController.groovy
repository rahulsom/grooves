package grooves.boot.jpa.controllers

import grooves.boot.jpa.domain.Patient
import grooves.boot.jpa.queries.PatientAccountQuery
import grooves.boot.jpa.queries.PatientHealthQuery
import grooves.boot.jpa.repositories.PatientRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * Serves Patient Resources over HTTP
 *
 * @author Rahul Somasunderam
 */
@RestController
@SuppressWarnings(['ThrowRuntimeException'])
class PatientController {

    @Autowired PatientRepository patientRepository
    @Autowired PatientAccountQuery patientAccountQuery
    @Autowired PatientHealthQuery patientHealthQuery

    @GetMapping('/patient')
    List<Patient> list() {
        patientRepository.findAll()
    }

    @GetMapping('/patient/show/{id}')
    Patient show(@PathVariable('id') Long id) {
        patientRepository.getReferenceById(id)
    }

    @GetMapping('/patient/account/{id}')
    ResponseEntity<?> account(
            @PathVariable('id') Long id,
            @RequestParam(required = false, name = 'version') Long version,
            @RequestParam(required = false, name = 'date') @DateTimeFormat(pattern = 'yyyy-MM-dd') Date date) {
        def patient = patientRepository.getReferenceById(id)
        def snapshot = version != null ?
                patientAccountQuery.computeSnapshot(patient, version) :
                date ?
                patientAccountQuery.computeSnapshot(patient, date) :
                patientAccountQuery.computeSnapshot(patient, Long.MAX_VALUE)
        ResponseEntity.ok(snapshot)
    }

    @GetMapping('/patient/health/{id}')
    ResponseEntity<?> health(
            @PathVariable('id') Long id,
            @RequestParam(required = false, name = 'version') Long version,
            @RequestParam(required = false, name = 'date') @DateTimeFormat(pattern = 'yyyy-MM-dd') Date date) {
        def patient = patientRepository.getReferenceById(id)
        def snapshot = version != null ?
                patientHealthQuery.computeSnapshot(patient, version) :
                date ?
                patientHealthQuery.computeSnapshot(patient, date) :
                patientHealthQuery.computeSnapshot(patient, Long.MAX_VALUE)
        ResponseEntity.ok(snapshot)
    }
}
