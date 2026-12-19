package com.networkproxy.dto;

import java.time.Instant;

public record ClientSummary(
        String clientIp,
        String deviceName,
        String manualAlias,
        String macAddress,
        long totalRequests,
        long allowed,
        long blocked,
        long errors,
        Instant lastSeen
) {
}
