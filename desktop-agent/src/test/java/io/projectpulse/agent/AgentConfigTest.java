package io.projectpulse.agent;

import io.projectpulse.agent.model.AgentConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class AgentConfigTest {

    @Test
    void defaultConfig_HasExpectedValues() {
        AgentConfig config = new AgentConfig();
        assertEquals("http://localhost:8080", config.getServerUrl());
        assertNotNull(config.getDeviceIdentifier());
        assertTrue(config.getDeviceIdentifier().startsWith("dev-"));
        assertNotNull(config.getDeviceName());
    }

    @Test
    void settersAndGetters_WorkCorrectly() {
        AgentConfig config = new AgentConfig();
        config.setServerUrl("https://pulse.myorg.io");
        config.setAuthToken("jwt-token-123");
        config.setProjectId(42L);
        config.setMonitoredDirectory("/workspace/project");

        assertEquals("https://pulse.myorg.io", config.getServerUrl());
        assertEquals("jwt-token-123", config.getAuthToken());
        assertEquals(42L, config.getProjectId());
        assertEquals("/workspace/project", config.getMonitoredDirectory());
    }

    @Test
    void savedConfigDoesNotPersistAuthenticationToken(@TempDir Path tempDir) throws IOException {
        File configFile = tempDir.resolve("projectpulse-agent.properties").toFile();
        Files.writeString(configFile.toPath(), "serverUrl=http://localhost:8080\nauthToken=legacy-token\n");

        AgentConfig config = AgentConfig.load(configFile);
        assertEquals("", config.getAuthToken());
        config.setAuthToken("session-token");
        config.save();

        String savedProperties = Files.readString(configFile.toPath());
        assertFalse(savedProperties.contains("authToken"));
        assertFalse(savedProperties.contains("legacy-token"));
        assertFalse(savedProperties.contains("session-token"));
        assertEquals("", AgentConfig.load(configFile).getAuthToken());
    }
}
