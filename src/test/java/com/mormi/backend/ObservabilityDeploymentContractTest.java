package com.mormi.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ObservabilityDeploymentContractTest {

    @Test
    void productionExposesPrometheusOnAnUnpublishedManagementPort() throws IOException {
        String dependencies = Files.readString(Path.of("build.gradle"));
        String productionConfig = Files.readString(Path.of("src/main/resources/application-dev.yml"));
        String deployment = Files.readString(Path.of("deploy/ncp-deploy.sh"));

        assertThat(dependencies)
                .contains("spring-boot-starter-actuator")
                .contains("micrometer-registry-prometheus");
        assertThat(productionConfig)
                .contains("port: ${MANAGEMENT_PORT:9091}")
                .contains("include: health,prometheus")
                .contains("http.server.requests: true")
                .contains("http.server.requests: 5ms")
                .contains("http.server.requests: 60s");

        // Prometheus will join mormi-services and scrape mormi-backend:9091.
        // Neither the application nor its management port may be published by Docker.
        assertThat(deployment)
                .contains("--network \"${NETWORK}\"")
                .doesNotContain("-p 8080:8080")
                .doesNotContain("-p 9091:9091");
    }
}
