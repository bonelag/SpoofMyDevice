package com.devicespooflab.hooks.utils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.AccessDeniedException;
import java.nio.file.StandardCopyOption;

/** A startup reader sees one complete saved state, never a truncate/write intermediate. */
public final class AtomicProfileStateWriter {
    private AtomicProfileStateWriter() { }

    public static void write(File target, String content, boolean shared) throws IOException {
        File parent = target.getAbsoluteFile().getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) {
            throw new IOException("Profile state directory unavailable");
        }
        File staged = File.createTempFile(".smd-state-", ".tmp", parent);
        try {
            try (FileOutputStream output = new FileOutputStream(staged)) {
                output.write(content.getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            if (shared && (!staged.setReadable(true, false) || !staged.setWritable(true, false))) {
                throw new IOException("Shared profile state permissions unavailable");
            }
            for (int attempt = 0; ; attempt++) {
                try {
                    Files.move(staged.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                    break;
                } catch (AccessDeniedException sharingFailure) {
                    // Windows readers/scanners can briefly deny replacement. Keep the
                    // old complete file and retry atomically, never truncate as fallback.
                    if (attempt >= 20) throw sharingFailure;
                    try { Thread.sleep(5); }
                    catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Atomic profile replacement interrupted", interrupted);
                    }
                }
            }
        } finally {
            Files.deleteIfExists(staged.toPath());
        }
    }
}
