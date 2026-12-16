package io.projectpulse.agent;

import io.projectpulse.agent.model.TrackedEvent;
import io.projectpulse.agent.watcher.FileSystemWatcherService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

class FileSystemWatcherIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    void detectsRealCreateModifyAndDeleteEvents() throws Exception {
        List<TrackedEvent> captured = new CopyOnWriteArrayList<>();
        FileSystemWatcherService watcher = new FileSystemWatcherService(tempDir, captured::add);

        watcher.start();
        try {
            Thread.sleep(350);

            Path testFile = tempDir.resolve("Main.java");
            Files.writeString(testFile, "public class Main {}\n");
            Thread.sleep(350);

            Files.writeString(testFile, "public class Main { int x = 1; }\n");
            Thread.sleep(350);

            Files.delete(testFile);
            Thread.sleep(500);

            assertFalse(captured.isEmpty(), "Expected filesystem events to be captured");
            boolean hasCreateOrModify = captured.stream().anyMatch(e ->
                    ("CREATE".equals(e.getEventType()) || "MODIFY".equals(e.getEventType()))
                            && "Main.java".equals(e.getFilePath()));
            boolean hasDelete = captured.stream().anyMatch(e ->
                    "DELETE".equals(e.getEventType()) && "Main.java".equals(e.getFilePath()));

            assertTrue(hasCreateOrModify, "Expected CREATE or MODIFY event for Main.java");
            assertTrue(hasDelete, "Expected DELETE event for Main.java");
        } finally {
            watcher.stop();
        }
    }
}
