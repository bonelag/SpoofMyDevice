package com.devicespooflab.hooks.utils;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;

/** Complete transactions in an existing shared file when directory rename is denied. */
public final class LockedProfileStateFile {
    private LockedProfileStateFile() { }
    private static FileLock lock(FileChannel channel, boolean shared) throws IOException {
        for (int attempt = 0; attempt < 40; attempt++) {
            try {
                FileLock lock = channel.tryLock(0, Long.MAX_VALUE, shared);
                if (lock != null) return lock;
            } catch (OverlappingFileLockException busy) { }
            try { Thread.sleep(5); }
            catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IOException("Profile state transaction interrupted", error);
            }
        }
        throw new IOException("Profile state transaction is busy");
    }
    public static void write(File target, String content) throws IOException {
        if (!target.isFile()) throw new IOException("Existing shared state file unavailable");
        try (RandomAccessFile file = new RandomAccessFile(target, "rw");
             FileLock transaction = lock(file.getChannel(), false)) {
            file.setLength(0);
            file.write(content.getBytes(StandardCharsets.UTF_8));
            file.getFD().sync();
        }
    }
    public static byte[] read(File target, int maximumBytes) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(target, "r");
             FileLock transaction = lock(file.getChannel(), true)) {
            long length = file.length();
            if (length > maximumBytes) throw new IOException("Profile state exceeds size limit");
            byte[] bytes = new byte[(int) length];
            file.readFully(bytes);
            return bytes;
        }
    }
}
