package com.devicespooflab.hooks.utils;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.Test;

public class LockedProfileStateFileTest {
    @Test public void readersCannotObservePartialExistingFileUpdates() throws Exception {
        Path directory = Files.createTempDirectory("smd-locked-");
        Path target = directory.resolve("state.json");
        String first = "Samsung" + "x".repeat(32768);
        String second = "Xiaomi" + "y".repeat(32768);
        Files.writeString(target, first);
        var worker = Executors.newSingleThreadExecutor();
        try {
            var writing = worker.submit(() -> {
                try {
                    for (int index = 0; index < 20; index++) {
                        LockedProfileStateFile.write(target.toFile(), index % 2 == 0 ? second : first);
                    }
                } catch (Exception error) { throw new AssertionError(error); }
            });
            do {
                String value = new String(LockedProfileStateFile.read(target.toFile(), 1024 * 1024), StandardCharsets.UTF_8);
                assertTrue(value.equals(first) || value.equals(second));
            } while (!writing.isDone());
            writing.get(5, TimeUnit.SECONDS);
        } finally {
            worker.shutdownNow();
            worker.awaitTermination(5, TimeUnit.SECONDS);
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }
}
