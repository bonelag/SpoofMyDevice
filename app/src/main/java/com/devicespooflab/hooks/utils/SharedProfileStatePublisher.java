package com.devicespooflab.hooks.utils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Complete shared publication on ROMs denying app-side rename in shell data. */
public final class SharedProfileStatePublisher {
    @FunctionalInterface public interface Writer { void write(File target, String content) throws Exception; }
    @FunctionalInterface public interface Copier { void copy(File source, File target) throws Exception; }
    private SharedProfileStatePublisher() { }

    public static void publish(File target, String content, File privateCache, Writer local, Copier privileged)
        throws Exception {
        try {
            local.write(target, content);
        } catch (Exception localFailure) {
            try {
                LockedProfileStateFile.write(target, content);
                String published = new String(LockedProfileStateFile.read(target, 4 * 1024 * 1024), StandardCharsets.UTF_8);
                if (!content.equals(published)) throw new IOException("Shared transaction verification failed");
                return;
            } catch (Exception existingFileFailure) { localFailure.addSuppressed(existingFileFailure); }
            File staged = File.createTempFile(".smd-publish-", ".json", privateCache);
            try {
                AtomicProfileStateWriter.write(staged, content, false);
                try { privileged.copy(staged, target); }
                catch (Exception rootFailure) {
                    rootFailure.addSuppressed(localFailure);
                    throw rootFailure;
                }
            } finally { Files.deleteIfExists(staged.toPath()); }
        }
        String published = new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8);
        if (!content.equals(published)) throw new IOException("Shared startup configuration does not match saved profile state");
    }
}
