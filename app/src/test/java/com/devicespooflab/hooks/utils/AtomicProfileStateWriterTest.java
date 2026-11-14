package com.devicespooflab.hooks.utils;

import static org.junit.Assert.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.Test;

public class AtomicProfileStateWriterTest {
    @Test public void concurrentStartupReadersOnlyObserveCompleteOldOrNewState() throws Exception {
        Path directory = Files.createTempDirectory("smd-atomic-state-");
        Path target = directory.resolve("state.json");
        String oldState = "{\"profile\":\"old\",\"content\":\"" + "a".repeat(32768) + "\"}";
        String newState = "{\"profile\":\"new\",\"content\":\"" + "b".repeat(32768) + "\"}";
        var worker = Executors.newSingleThreadExecutor();
        try {
            AtomicProfileStateWriter.write(target.toFile(), oldState, false);
            var writing = worker.submit(() -> {
                try {
                    for (int index = 0; index < 20; index++) {
                        AtomicProfileStateWriter.write(target.toFile(), index % 2 == 0 ? newState : oldState, false);
                    }
                } catch (Exception error) { throw new AssertionError(error); }
            });
            do {
                String read = Files.readString(target);
                assertTrue("Never expose a truncated or partial state", read.equals(oldState) || read.equals(newState));
                Thread.yield();
            } while (!writing.isDone());
            writing.get(5, TimeUnit.SECONDS);
        } finally {
            worker.shutdownNow();
            worker.awaitTermination(5, TimeUnit.SECONDS);
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    @Test public void replacementRetainsUtf8ContentAndRemovesItsStagingFile() throws Exception {
        Path directory = Files.createTempDirectory("smd-atomic-state-");
        Path target = directory.resolve("state.json");
        try {
            AtomicProfileStateWriter.write(target.toFile(), "{\"profile\":\"Galaxy\"}", false);
            assertEquals("{\"profile\":\"Galaxy\"}", Files.readString(target));
            try (var files = Files.list(directory)) { assertEquals(1, files.count()); }
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }
}
