package com.devicespooflab.hooks.utils;

import static org.junit.Assert.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;

public class SharedProfileStatePublisherTest {
    @Test public void deniedLocalRenameUsesVerifiedPrivilegedPublicationInsteadOfStaleSamsungState() throws Exception {
        Path directory = Files.createTempDirectory("smd-publisher-");
        Path target = directory.resolve("state.json");
        try {
            AtomicProfileStateWriter.write(target.toFile(), "Samsung", false);
            SharedProfileStatePublisher.publish(target.toFile(), "Xiaomi", directory.toFile(),
                (file, content) -> { throw new IOException("ROM denies rename"); },
                (source, destination) -> AtomicProfileStateWriter.write(destination,
                    Files.readString(source.toPath()), false));
            assertEquals("Xiaomi", Files.readString(target));
            try (var files = Files.list(directory)) { assertEquals(1, files.count()); }
        } finally { Files.deleteIfExists(target); Files.deleteIfExists(directory); }
    }
    @Test public void missingExistingFileAndDeniedRootIsReported() throws Exception {
        Path directory = Files.createTempDirectory("smd-publisher-");
        Path target = directory.resolve("state.json");
        try {
            assertThrows(IOException.class, () -> SharedProfileStatePublisher.publish(target.toFile(), "Xiaomi", directory.toFile(),
                (file, content) -> { throw new IOException("denied"); },
                (source, destination) -> { throw new IOException("root denied"); }));
            assertFalse(Files.exists(target));
        } finally { Files.deleteIfExists(target); Files.deleteIfExists(directory); }
    }
    @Test public void successfulCopyWithoutMatchingContentIsNotReportedAsSaved() throws Exception {
        Path directory = Files.createTempDirectory("smd-publisher-");
        Path target = directory.resolve("state.json");
        try {
            assertThrows(IOException.class, () -> SharedProfileStatePublisher.publish(target.toFile(), "Xiaomi", directory.toFile(),
                (file, content) -> { throw new IOException("denied"); },
                (source, destination) -> AtomicProfileStateWriter.write(destination, "Samsung", false)));
        } finally { Files.deleteIfExists(target); Files.deleteIfExists(directory); }
    }
}
