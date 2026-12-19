package com.networkproxy.logging;

import com.networkproxy.repository.LogRepository;
import com.networkproxy.security.AccessControlService;
import com.networkproxy.security.AccessRule;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class ConnectionLogger {
    private static final long LEARNED_DEVICE_NAME_TTL_MILLIS = 12L * 60 * 60 * 1_000L;
    private static final int MAX_LEARNED_DEVICE_NAMES = 512;

    private final ConnectionLogWriter logWriter;
    private final DeviceInfoResolver deviceInfoResolver;
    private final ConcurrentMap<String, LearnedDeviceName> learnedDeviceNames =
            new ConcurrentHashMap<>();

    public ConnectionLogger(LogRepository logRepository) {
        this(Objects.requireNonNull(logRepository, "Log repository is required"),
                new SystemDeviceInfoResolver());
    }

    public ConnectionLogger(LogRepository logRepository,
                            DeviceInfoResolver deviceInfoResolver) {
        this((ConnectionLogWriter) Objects.requireNonNull(
                        logRepository, "Log repository is required"),
                deviceInfoResolver);
    }

    public ConnectionLogger(ConnectionLogWriter logWriter) {
        this(logWriter, DeviceInfoResolver.NOOP);
    }

    public ConnectionLogger(ConnectionLogWriter logWriter,
                            DeviceInfoResolver deviceInfoResolver) {
        this.logWriter = Objects.requireNonNull(logWriter, "Log writer is required");
        this.deviceInfoResolver = Objects.requireNonNull(
                deviceInfoResolver, "Device info resolver is required");
    }
    public boolean log(
            AccessControlService.AccessRequest request,
            AccessControlService.AccessDecision decision
    ) {
        ConnectionLog.ExecutionStatus status =
                decision.action() == AccessRule.Action.BLOCK
                        ? ConnectionLog.ExecutionStatus.BLOCKED
                        : ConnectionLog.ExecutionStatus.CONNECTED;
        return log(request, decision, status, null);
    }
    public boolean log(
            AccessControlService.AccessRequest request,
            AccessControlService.AccessDecision decision,
            ConnectionLog.ExecutionStatus executionStatus,
            String errorMessage
    ) {
        return log(request, decision, executionStatus, errorMessage, null);
    }

    public boolean log(
            AccessControlService.AccessRequest request,
            AccessControlService.AccessDecision decision,
            ConnectionLog.ExecutionStatus executionStatus,
            String errorMessage,
            String deviceNameHint
    ) {
        Objects.requireNonNull(request, "Access request is required");
        Objects.requireNonNull(decision, "Access decision is required");
        Objects.requireNonNull(executionStatus, "Execution status is required");

        Long matchedRuleId = decision.matchedRule() == null
                ? null
                : decision.matchedRule().id();
        ClientDeviceInfo deviceInfo = resolveDeviceInfo(request.clientIp());
        String deviceName = resolveDeviceName(
                request.clientIp(), deviceInfo.deviceName(), deviceNameHint);

        try {
            ConnectionLog log = new ConnectionLog(
                    LocalDateTime.now(ZoneOffset.UTC),
                    request.clientIp(),
                    deviceName,
                    deviceInfo.macAddress(),
                    normalizeTarget(request.destinationHost(), request.destinationIp()),
                    request.destinationPort(),
                    request.protocol(),
                    decision.action(),
                    matchedRuleId,
                    decision.reason(),
                    executionStatus,
                    errorMessage
            );
            logWriter.insert(log);
            return true;
        } catch (SQLException exception) {
            System.err.println("ConnectionLogger: failed to persist connection log"
                    + " (SQLState=" + safeSqlState(exception.getSQLState()) + ")");
            return false;
        } catch (RuntimeException exception) {
            System.err.println("ConnectionLogger: failed to create connection log"
                    + " (" + exception.getClass().getSimpleName() + ")");
            return false;
        }
    }

    private ClientDeviceInfo resolveDeviceInfo(String clientIp) {
        try {
            ClientDeviceInfo info = deviceInfoResolver.resolve(clientIp);
            return info == null ? ClientDeviceInfo.EMPTY : info;
        } catch (RuntimeException exception) {
            System.err.println("ConnectionLogger: failed to resolve device info"
                    + " (" + exception.getClass().getSimpleName() + ")");
            return ClientDeviceInfo.EMPTY;
        }
    }

    private String resolveDeviceName(
            String clientIp, String resolvedName, String deviceNameHint
    ) {
        if (resolvedName != null && !resolvedName.isBlank()) {
            return resolvedName;
        }
        String hint = normalizeDeviceNameHint(deviceNameHint);
        long now = System.currentTimeMillis();
        String key = clientIp == null ? null : clientIp.trim();
        if (key != null && !key.isEmpty() && hint != null) {
            if (learnedDeviceNames.size() >= MAX_LEARNED_DEVICE_NAMES
                    && !learnedDeviceNames.containsKey(key)) {
                learnedDeviceNames.clear();
            }
            learnedDeviceNames.put(
                    key,
                    new LearnedDeviceName(hint, now + LEARNED_DEVICE_NAME_TTL_MILLIS));
        }
        if (key == null || key.isEmpty()) {
            return hint;
        }
        LearnedDeviceName learned = learnedDeviceNames.get(key);
        if (learned == null) {
            return hint;
        }
        if (learned.expiresAtMillis() <= now) {
            learnedDeviceNames.remove(key, learned);
            return hint;
        }
        return learned.deviceName();
    }

    private static String normalizeDeviceNameHint(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= 128 ? trimmed : trimmed.substring(0, 128);
    }

    private record LearnedDeviceName(String deviceName, long expiresAtMillis) {
    }

    private static String normalizeTarget(String destinationHost, String destinationIp) {
        if (destinationHost != null && !destinationHost.isBlank()) {
            return destinationHost.trim().toLowerCase(java.util.Locale.ROOT);
        }
        return destinationIp == null ? null : destinationIp.trim();
    }

    private static String safeSqlState(String sqlState) {
        return sqlState == null || sqlState.isBlank() ? "unknown" : sqlState;
    }
}
