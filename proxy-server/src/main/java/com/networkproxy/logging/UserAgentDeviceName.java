package com.networkproxy.logging;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Best-effort extraction of a device model from a proxy request's User-Agent.
 *
 * <p>Many phones do not publish a hostname through reverse DNS or NetBIOS, but
 * their plain HTTP requests (and sometimes CONNECT headers) include a
 * User-Agent such as {@code Dalvik/2.1.0 (Linux; U; Android 15; V2405A Build/...)}
 * or {@code Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/...)}. This parser
 * extracts that model as a fallback label. Generic or reduced User-Agents
 * (for example Chrome's {@code Android 10; K}) return {@code null}.</p>
 */
public final class UserAgentDeviceName {

    private static final Pattern USER_AGENT_HEADER = Pattern.compile(
            "(?im)^[ \\t]*User-Agent[ \\t]*:[ \\t]*(.*?)[ \\t]*\\r?$");
    private static final Pattern PARENTHESIS = Pattern.compile("\\(([^)]*)\\)");
    private static final Pattern ANDROID_WORD = Pattern.compile("(?i)\\bandroid\\b");
    private static final Pattern ANDROID_VERSION =
            Pattern.compile("(?i)^android\\s+[0-9]+(?:\\.[0-9]+)*$");
    private static final Pattern PURE_NUMBER = Pattern.compile("^[0-9]+(?:\\.[0-9]+)*$");
    private static final Pattern LOCALE =
            Pattern.compile("(?i)^[a-z]{2,3}(?:[-_][a-z0-9]{2,4})?$");
    private static final Pattern BUILD_SUFFIX =
            Pattern.compile("(?i)\\s+build/.*$");
    private static final Pattern APPLE_OS =
            Pattern.compile("(?i)\\b(iphone|ipad)\\b.*?\\bOS\\s+([0-9_]+)");
    private static final Set<String> IGNORED_TOKENS = Set.of(
            "u", "wv", "mobile", "tablet", "tv", "wear", "k",
            "linux", "android", "arm", "armv7", "armv8", "aarch64",
            "x86", "x64", "x86_64");

    private UserAgentDeviceName() {
    }

    /**
     * Finds a User-Agent header in a raw HTTP header block and derives a
     * device label from it.
     */
    public static String fromHeaderBlock(String headerBlock) {
        if (headerBlock == null || headerBlock.isBlank()) {
            return null;
        }
        Matcher matcher = USER_AGENT_HEADER.matcher(headerBlock);
        while (matcher.find()) {
            String deviceName = fromUserAgent(matcher.group(1));
            if (deviceName != null) {
                return deviceName;
            }
        }
        return null;
    }

    public static String fromUserAgent(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return null;
        }
        String value = userAgent.trim();
        if (value.length() > 1_024) {
            value = value.substring(0, 1_024);
        }
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.contains("android")) {
            return extractAndroidModel(value);
        }
        if (lower.contains("iphone") || lower.contains("ipad")) {
            return extractAppleDevice(value);
        }
        return null;
    }

    private static String extractAndroidModel(String userAgent) {
        Matcher paren = PARENTHESIS.matcher(userAgent);
        while (paren.find()) {
            String inside = paren.group(1);
            if (!ANDROID_WORD.matcher(inside).find()) {
                continue;
            }
            String model = modelFromAndroidSegments(inside);
            if (model != null) {
                return model;
            }
        }
        return null;
    }

    private static String modelFromAndroidSegments(String inside) {
        String[] parts = inside.split(";");
        int androidIndex = -1;
        for (int i = 0; i < parts.length; i++) {
            if (ANDROID_WORD.matcher(parts[i]).find()) {
                androidIndex = i;
                break;
            }
        }
        if (androidIndex < 0) {
            return null;
        }

        String fallback = null;
        for (int i = androidIndex + 1; i < parts.length; i++) {
            String part = parts[i].trim();
            if (part.isEmpty()) {
                continue;
            }
            if (part.toLowerCase(Locale.ROOT).contains("build/")) {
                String beforeBuild = BUILD_SUFFIX.matcher(part).replaceFirst("").trim();
                String candidate = cleanCandidate(beforeBuild);
                if (candidate != null) {
                    return candidate;
                }
                continue;
            }
            if (fallback == null) {
                fallback = cleanCandidate(part);
            }
        }
        return fallback;
    }

    private static String cleanCandidate(String raw) {
        if (raw == null) {
            return null;
        }
        String value = BUILD_SUFFIX.matcher(raw.trim()).replaceFirst("").trim();
        value = value.replaceAll("\\s+", " ");
        if (value.isEmpty() || value.length() > 64) {
            return null;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        if (IGNORED_TOKENS.contains(lower)) {
            return null;
        }
        if (ANDROID_VERSION.matcher(value).matches()
                || PURE_NUMBER.matcher(value).matches()
                || LOCALE.matcher(value).matches()) {
            return null;
        }
        if (value.indexOf('/') >= 0 || value.indexOf('\\') >= 0) {
            return null;
        }
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character < 0x20 || character == 0x7f) {
                return null;
            }
        }
        return value;
    }

    private static String extractAppleDevice(String userAgent) {
        Matcher matcher = APPLE_OS.matcher(userAgent);
        if (!matcher.find()) {
            return null;
        }
        String family = matcher.group(1).equalsIgnoreCase("ipad") ? "iPad" : "iPhone";
        String version = matcher.group(2).replace('_', '.');
        return family + " (iOS " + version + ")";
    }
}
