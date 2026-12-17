package com.networkproxy.logging;

/**
 * Device identification resolved for a connecting client IP.
 * Both fields are optional because reverse DNS or ARP lookup may fail.
 */
public record ClientDeviceInfo(String deviceName, String macAddress) {

    public static final ClientDeviceInfo EMPTY = new ClientDeviceInfo(null, null);

    public ClientDeviceInfo {
        deviceName = normalize(deviceName, 128);
        macAddress = normalize(macAddress, 32);
    }

    private static String normalize(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= maxLength
                ? trimmed
                : trimmed.substring(0, maxLength);
    }
}
