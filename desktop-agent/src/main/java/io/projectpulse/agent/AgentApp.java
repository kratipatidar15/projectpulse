package io.projectpulse.agent;

import io.projectpulse.agent.gui.AgentMainWindow;
import io.projectpulse.agent.model.AgentConfig;
import io.projectpulse.agent.model.TrackedEvent;
import io.projectpulse.agent.net.BackendApiClient;
import io.projectpulse.agent.queue.OfflineEventQueue;
import io.projectpulse.agent.watcher.FileSystemWatcherService;

import javax.swing.*;
import java.awt.*;
import java.io.Console;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class AgentApp {

    public static void main(String[] args) {
        System.out.println("=====================================================");
        System.out.println(" ProjectPulse Desktop Tracking Agent v1.0.0");
        System.out.println(" Cross-Platform Consent-Based Filesystem Telemetry");
        System.out.println("=====================================================");

        AgentConfig config = AgentConfig.load();
        OfflineEventQueue eventQueue = new OfflineEventQueue();

        // Register graceful shutdown hook to persist undelivered queue events
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\nShutting down ProjectPulse Desktop Agent...");
            eventQueue.persistToDisk();
            System.out.println("Agent state persisted cleanly.");
        }));

        boolean headless = GraphicsEnvironment.isHeadless();
        String cliDir = null;
        Long requestedOrgId = null;
        Long requestedProjectId = null;
        for (String arg : args) {
            if ("--headless".equalsIgnoreCase(arg)) {
                headless = true;
            } else if (arg.startsWith("--dir=")) {
                cliDir = arg.substring(6).trim();
            } else if (arg.startsWith("--server=")) {
                config.setServerUrl(arg.substring(9).trim());
            } else if (arg.startsWith("--org-id=")) {
                try {
                    requestedOrgId = Long.parseLong(arg.substring(9).trim());
                } catch (NumberFormatException e) {
                    System.err.println("Organization ID must be a number.");
                    return;
                }
            } else if (arg.startsWith("--project-id=")) {
                try {
                    requestedProjectId = Long.parseLong(arg.substring(13).trim());
                } catch (NumberFormatException e) {
                    System.err.println("Project ID must be a number.");
                    return;
                }
            }
        }

        if (headless) {
            runHeadless(config, eventQueue, cliDir, requestedOrgId, requestedProjectId);
        } else {
            runGui(config, eventQueue);
        }
    }

    private static void runGui(AgentConfig config, OfflineEventQueue eventQueue) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            try {
                for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                    if ("Nimbus".equals(info.getName())) {
                        UIManager.setLookAndFeel(info.getClassName());
                        break;
                    }
                }
            } catch (Exception ignored2) {}
        }

        SwingUtilities.invokeLater(() -> {
            AgentMainWindow mainWindow = new AgentMainWindow(config, eventQueue);
            mainWindow.setVisible(true);
        });
    }

    private static void runHeadless(AgentConfig config, OfflineEventQueue eventQueue,
                                    String cliDir, Long requestedOrgId, Long requestedProjectId) {
        System.out.println("Running in Headless / Service Mode.");
        System.out.println("Server URL: " + config.getServerUrl());
        System.out.println("Device ID: " + config.getDeviceIdentifier());

        String targetDir = cliDir != null ? cliDir : config.getMonitoredDirectory();
        if (targetDir == null || targetDir.isBlank()) {
            System.err.println("No monitored directory configured. Pass --dir=\"C:\\path\\to\\project\".");
            return;
        }

        File folder = new File(targetDir);
        if (!folder.exists() || !folder.isDirectory()) {
            System.err.println("Target directory does not exist or is not a directory: " + targetDir);
            return;
        }

        Console console = System.console();
        if (console == null) {
            System.err.println("Interactive sign-in requires a terminal. Run this CLI task in an interactive terminal.");
            return;
        }

        BackendApiClient apiClient = new BackendApiClient(config.getServerUrl(), "");
        try {
            String email = console.readLine("ProjectPulse email: ");
            char[] password = console.readPassword("Password: ");
            if (email == null || password == null || password.length == 0) {
                System.err.println("Email and password are required.");
                return;
            }

            Map<String, Object> login;
            try {
                login = apiClient.login(email.trim(), new String(password));
            } finally {
                Arrays.fill(password, '\0');
            }

            List<Map<String, Object>> orgs = apiClient.fetchOrganizations();
            Long organizationId = selectOrganization(console, orgs, requestedOrgId, (Long) login.get("activeOrgId"));
            if (organizationId == null) {
                System.err.println("No valid organization selected.");
                return;
            }

            List<Map<String, Object>> projects = apiClient.fetchProjects(organizationId);
            if (projects.isEmpty()) {
                System.err.println("No authorized projects are available in organization " + organizationId + ".");
                return;
            }

            Long projectId = selectProject(console, projects, requestedProjectId);
            if (projectId == null) {
                System.err.println("No valid project was selected.");
                return;
            }

            String consent = console.readLine("Authorize monitoring '%s' (metadata only, no file contents uploaded)? [y/N]: ",
                    folder.getAbsolutePath());
            if (consent == null || !consent.trim().equalsIgnoreCase("y")) {
                System.out.println("Monitoring consent not granted. Exiting.");
                return;
            }

            apiClient.registerDevice(config.getDeviceIdentifier(), config.getDeviceName(), System.getProperty("os.name"));
            config.setMonitoredDirectory(folder.getAbsolutePath());
            config.setProjectId(projectId);
            config.save();

            ScheduledExecutorService syncExecutor = Executors.newSingleThreadScheduledExecutor();
            FileSystemWatcherService watcher = new FileSystemWatcherService(folder.toPath(), event -> {
                System.out.printf("[%s] %s (%s) %d bytes%n",
                        event.getEventType(),
                        event.getFilePath(),
                        event.getClientEventId(),
                        event.getFileSizeBytes() != null ? event.getFileSizeBytes() : 0);
                eventQueue.enqueue(event);
            });
            try {
                watcher.start();
                syncExecutor.scheduleWithFixedDelay(() -> {
                    List<TrackedEvent> batch = eventQueue.pollBatch(50);
                    if (batch.isEmpty()) return;

                    if (apiClient.uploadActivityBatch(projectId, config.getDeviceIdentifier(), batch)) {
                        System.out.printf("Uploaded %d event(s).%n", batch.size());
                    } else {
                        eventQueue.requeueFront(batch);
                        System.err.printf("Upload failed; %d event(s) queued for retry.%n", batch.size());
                    }
                }, 3, 3, TimeUnit.SECONDS);

                System.out.println("Signed in as " + login.get("fullName") + ".");
                System.out.println("Monitoring project " + projectId + " at " + folder.getAbsolutePath());
                System.out.println("Watcher active. Press Ctrl+C to stop.");
                Thread.currentThread().join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                watcher.stop();
                syncExecutor.shutdownNow();
                eventQueue.persistToDisk();
            }
        } catch (Exception e) {
            System.err.println("Could not start authenticated monitoring: " + e.getMessage());
        }
    }

    private static Long selectOrganization(Console console, List<Map<String, Object>> orgs,
                                           Long requestedOrgId, Long fallbackOrgId) {
        if (orgs == null || orgs.isEmpty()) return fallbackOrgId;
        if (requestedOrgId != null) {
            for (Map<String, Object> org : orgs) {
                if (((Number) org.get("id")).longValue() == requestedOrgId) return requestedOrgId;
            }
            return null;
        }
        if (orgs.size() == 1) return ((Number) orgs.get(0).get("id")).longValue();

        System.out.println("Available organizations:");
        for (Map<String, Object> org : orgs) {
            System.out.printf("  %s - %s%n", org.get("id"), org.get("name"));
        }
        String selection = console.readLine("Organization ID: ");
        try {
            long orgId = Long.parseLong(selection.trim());
            for (Map<String, Object> org : orgs) {
                if (((Number) org.get("id")).longValue() == orgId) return orgId;
            }
        } catch (NumberFormatException | NullPointerException ignored) {}
        return null;
    }

    private static Long selectProject(Console console, List<Map<String, Object>> projects, Long requestedProjectId) {
        for (Map<String, Object> project : projects) {
            Long id = ((Number) project.get("id")).longValue();
            if (requestedProjectId != null && requestedProjectId.equals(id)) return id;
        }

        if (requestedProjectId != null) {
            System.err.println("Project " + requestedProjectId + " is not available in your selected organization.");
            return null;
        }
        if (projects.size() == 1) return ((Number) projects.get(0).get("id")).longValue();

        System.out.println("Available projects:");
        for (Map<String, Object> project : projects) {
            System.out.printf("  %s - %s (%s)%n", project.get("id"), project.get("name"), project.get("keyIdentifier"));
        }
        String selection = console.readLine("Project ID to monitor: ");
        try {
            Long projectId = Long.parseLong(selection.trim());
            for (Map<String, Object> project : projects) {
                if (((Number) project.get("id")).longValue() == projectId) return projectId;
            }
        } catch (NumberFormatException | NullPointerException e) {
            System.err.println("Project ID must be a number.");
        }
        return null;
    }
}
