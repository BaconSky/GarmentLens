package co.fikse.garmentlens;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Brings up Postgres + MinIO for tests via Testcontainers.
 * Postgres uses Spring Boot's @ServiceConnection auto-wiring;
 * MinIO has no @ServiceConnection support, so app.minio.* properties
 * are wired explicitly via DynamicPropertyRegistrar.
 */
@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));
    }

    @Bean
    MinIOContainer minioContainer() {
        return new MinIOContainer(DockerImageName.parse("minio/minio:latest"));
    }

    @Bean
    DynamicPropertyRegistrar minioProperties(MinIOContainer minio) {
        return registry -> {
            registry.add("app.minio.endpoint", minio::getS3URL);
            registry.add("app.minio.access-key", minio::getUserName);
            registry.add("app.minio.secret-key", minio::getPassword);
            registry.add("app.minio.region", () -> "us-east-1");
            registry.add("app.minio.bucket", () -> "test-garments");
        };
    }
}
