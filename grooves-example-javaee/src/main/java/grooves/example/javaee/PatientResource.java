package grooves.example.javaee;

import static io.reactivex.rxjava3.core.Flowable.fromPublisher;

import grooves.example.javaee.domain.Patient;
import grooves.example.javaee.domain.PatientAccount;
import grooves.example.javaee.domain.PatientHealth;
import grooves.example.javaee.queries.PatientAccountQuery;
import grooves.example.javaee.queries.PatientHealthQuery;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import javax.inject.Inject;
import javax.ws.rs.GET;
import javax.ws.rs.NotFoundException;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import org.jspecify.annotations.Nullable;

@Path("/patient")
public class PatientResource {

    @Inject
    private Database database;

    @Inject
    private PatientHealthQuery patientHealthQuery;

    @Inject
    private PatientAccountQuery patientAccountQuery;

    /**
     * Lists all patients.
     *
     * @return List of patients
     */
    @GET
    @Produces("application/json")
    public List<Patient> list() {
        return database.patients().toList();
    }

    /**
     * Lists all patients.
     *
     * @param id The patient's id
     *
     * @return List of patients
     */
    @GET
    @Path("show/{id}")
    @Produces("application/json")
    public @Nullable Patient show(@PathParam("id") Long id) {
        return database.patients()
                .filter(x -> Objects.equals(x.getId(), id))
                .findFirst()
                .orElse(null);
    }

    /**
     * Displays the health of a patient.
     *
     * @param id      The patients id
     * @param version The version requested
     * @param date    The date requested
     *
     * @return The Health of the patient
     */
    @GET
    @Path("health/{id}")
    @Produces("application/json")
    public PatientHealth health(
            @PathParam("id") Long id,
            @QueryParam("version") @Nullable Long version,
            @QueryParam("date") @Nullable Date date) {

        final var patient = show(id);
        if (patient == null) {
            throw new NotFoundException("No patient with id " + id);
        }

        final var computation = version != null
                ? patientHealthQuery.computeSnapshot(patient, version)
                : date != null
                        ? patientHealthQuery.computeSnapshot(patient, date)
                        : patientHealthQuery.computeSnapshot(patient, Long.MAX_VALUE);

        final var patientHealth = fromPublisher(computation).blockingFirst();

        if (patientHealth == null) {
            throw new RuntimeException("Could not compute account snapshot");
        }

        return patientHealth;
    }

    /**
     * Displays account information.
     *
     * @param id      The patients id
     * @param version The version requested
     * @param date    The date requested
     *
     * @return The Account of the patient
     */
    @GET
    @Path("account/{id}")
    @Produces("application/json")
    public PatientAccount account(
            @PathParam("id") Long id,
            @QueryParam("version") @Nullable Long version,
            @QueryParam("date") @Nullable Date date) {

        final var patient = show(id);
        if (patient == null) {
            throw new NotFoundException("No patient with id " + id);
        }

        final var computation = version != null
                ? patientAccountQuery.computeSnapshot(patient, version)
                : date != null
                        ? patientAccountQuery.computeSnapshot(patient, date)
                        : patientAccountQuery.computeSnapshot(patient, Long.MAX_VALUE);

        final var patientAccount = fromPublisher(computation).blockingFirst();

        if (patientAccount == null) {
            throw new RuntimeException("Could not compute account snapshot");
        }

        return patientAccount;
    }
}
