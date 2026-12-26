package grooves.example.javaee;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.rahulsom.grooves.test.AbstractPatientTest;
import com.github.rahulsom.grooves.test.RestClient;
import com.github.rahulsom.grooves.test.RestRequest;
import java.io.File;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/**
 * Acceptance test using Testcontainers with Open Liberty.
 *
 * @author Rahul Somasunderam
 */
class PatientTest extends AbstractPatientTest {

    static GenericContainer<?> libertyContainer;

    @BeforeAll
    static void setupSpec() {
        final var warFile = new File(System.getProperty("war.file.path", "build/libs/grooves-example-javaee-0.1.war"));
        if (!warFile.exists()) {
            throw new IllegalStateException(
                    "WAR file not found at " + warFile.getAbsolutePath() + ". Run './gradlew war' first.");
        }

        libertyContainer = new GenericContainer<>("icr.io/appcafe/open-liberty:full-java25-openj9-ubi-minimal")
                .withExposedPorts(9080)
                .withCopyFileToContainer(
                        MountableFile.forHostPath(warFile.toPath()), "/config/dropins/grooves-example-javaee.war")
                .withCopyFileToContainer(MountableFile.forClasspathResource("server.xml"), "/config/server.xml")
                .withEnv("WLP_LOGGING_CONSOLE_LOGLEVEL", "INFO")
                .withEnv("WLP_LOGGING_CONSOLE_FORMAT", "SIMPLE")
                .withLogConsumer(outputFrame -> System.out.println(
                        "[LIBERTY] " + outputFrame.getUtf8String().trim()))
                .waitingFor(Wait.forListeningPort().withStartupTimeout(Duration.ofMinutes(5)));

        libertyContainer.start();
    }

    @AfterAll
    static void cleanupSpec() {
        if (libertyContainer != null) {
            libertyContainer.stop();
        }
    }

    @Override
    public RestClient getRest() {
        final var host = libertyContainer.getHost();
        final var port = libertyContainer.getMappedPort(9080);
        return new RestClient("http://" + host + ":" + port + "/grooves-example-javaee/");
    }

    @ParameterizedTest
    @ValueSource(strings = {"health", "account"})
    void returnsNotFoundForUnknownPatient(String endpoint) {
        var response = getRest().get(new RestRequest("patient/" + endpoint + "/" + Long.MAX_VALUE));

        assertThat(response.getStatus()).isEqualTo(404);
    }

    @SuppressWarnings("EmptyMethod")
    @Test
    void contextLoads() {
        // Test to ensure Spring context loads
    }
}
