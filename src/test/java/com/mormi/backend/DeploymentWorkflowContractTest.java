package com.mormi.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DeploymentWorkflowContractTest {

    @Test
    void deploymentRequiresObservationIngestKeyFromTheVmEnvironmentFile() throws IOException {
        String workflow = Files.readString(Path.of(".github/workflows/deploy.yml"));
        String deployment = Files.readString(Path.of("deploy/ncp-deploy.sh"));

        assertThat(workflow).doesNotContain("secrets.MORMI_OBSERVATION_INGEST_KEY");
        assertThat(deployment).containsSubsequence(
                "for key in MORMI_DIALOGUE_BASE_URL MORMI_DIALOGUE_SERVICE_KEY MORMI_OBSERVATION_INGEST_KEY; do",
                "if [ -z \"$(env_value \"${key}\")\" ]; then",
                "echo \"${key} is not set in the env file\"",
                "exit 1",
                "docker network create",
                "--env-file \"${MORMI_ENV_FILE}\"");
    }
}
