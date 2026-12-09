package com.devicespooflab.hooks.utils;

/** Pure-Java formatting and matching helpers shared by hooks and JVM unit tests. */
public final class SpoofValueUtils {

    private static final String[] EMULATOR_KEYWORDS = {
        "goldfish",
        "ranchu",
        "vbox",
        "qemu"
    };

    private SpoofValueUtils() {
    }

    /** Formats a configured hex or decimal GSF ID into a positive signed 64-bit decimal string for gservices. */
    public static String formatGservicesGsfId(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.matches("\\d+")) {
            return trimmed;
        }
        String hex = trimmed.replace(":", "").replace("-", "").replace(" ", "");
        if (hex.startsWith("0x") || hex.startsWith("0X")) {
            hex = hex.substring(2);
        }
        if (hex.matches("[0-9a-fA-F]{1,16}")) {
            try {
                long signedPositive = Long.parseUnsignedLong(hex, 16) & Long.MAX_VALUE;
                return Long.toString(signedPositive);
            } catch (NumberFormatException ignored) {
            }
        }
        return trimmed;
    }

    /** Zero-allocation ASCII case-insensitive check for known emulator artifact paths. */
    public static boolean isEmulatorPath(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        for (String keyword : EMULATOR_KEYWORDS) {
            if (containsAsciiIgnoreCase(path, keyword)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAsciiIgnoreCase(String haystack, String lowerNeedle) {
        int needleLen = lowerNeedle.length();
        int maxStart = haystack.length() - needleLen;
        if (maxStart < 0) {
            return false;
        }
        char first = lowerNeedle.charAt(0);
        char firstUpper = (char) (first - ('a' - 'A'));
        for (int i = 0; i <= maxStart; i++) {
            char ch = haystack.charAt(i);
            if (ch != first && ch != firstUpper) {
                continue;
            }
            boolean match = true;
            for (int j = 1; j < needleLen; j++) {
                char c = haystack.charAt(i + j);
                char target = lowerNeedle.charAt(j);
                if (c != target && (c < 'A' || c > 'Z' || (char) (c + ('a' - 'A')) != target)) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return true;
            }
        }
        return false;
    }
}
