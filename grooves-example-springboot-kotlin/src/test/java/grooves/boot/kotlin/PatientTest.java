package grooves.boot.kotlin;

import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import com.github.rahulsom.grooves.test.AbstractPatientTest;
import com.github.rahulsom.grooves.test.RestClient;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;

@ContextConfiguration
@SpringBootTest(webEnvironment = RANDOM_PORT)
@Testcontainers
class PatientTest extends AbstractPatientTest {
    @Container
    private static final MongoDBContainer mongoDBContainer = new MongoDBContainer("mongo:4.4.0");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", PatientTest::getMongoDbUri);
    }

    private static String getMongoDbUri() {
        mongoDBContainer.start();
        return mongoDBContainer.getReplicaSetUrl("test");
    }

    @LocalServerPort
    int serverPort;

    @Override
    @NonNull
    public RestClient getRest() {
        return new RestClient("http://localhost:" + serverPort + "/");
    }

    @SuppressWarnings("EmptyMethod")
    @Test
    void contextLoads() {
        // Test to ensure Spring context loads
    }
}
