package com.networkproxy.logging;

import com.networkproxy.security.AccessControlService;
import com.networkproxy.security.AccessRule;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectionLoggerTest {

    private static final AccessControlService.AccessRequest REQUEST =
            new AccessControlService.AccessRequest(
                    "10.0.0.5", "Example.COM.", "93.184.216.34", 443, "HTTPS");

    @Test
    void logsAllowDecisionWithCompleteMetadata() {
        AtomicReference<ConnectionLog> captured = new AtomicReference<>();
        ConnectionLogger logger = new ConnectionLogger(log -> captured.set(log));
        AccessRule rule = rule(101, AccessRule.Action.ALLOW);
        AccessControlService.AccessDecision decision =
                new AccessControlService.AccessDecision(
                        AccessRule.Action.ALLOW,
                        AccessControlService.RULE_MATCH,
                        rule);
        LocalDateTime before = LocalDateTime.now(java.time.ZoneOffset.UTC);

        assertTrue(logger.log(REQUEST, decision));

        ConnectionLog log = captured.get();
        assertNotNull(log);
        assertEquals("10.0.0.5", log.clientIp());
        assertEquals("example.com", log.target());
        assertEquals(443, log.targetPort());
        assertEquals("HTTPS", log.protocol());
        assertEquals(AccessRule.Action.ALLOW, log.decision());
        assertEquals(101L, log.matchedRuleId());
        assertEquals(AccessControlService.RULE_MATCH, log.reasonCode());
        assertEquals(ConnectionLog.ExecutionStatus.CONNECTED, log.executionStatus());
        assertTrue(!log.occurredAtUtc().isBefore(before));
    }

    @Test
    void logsBlockDecisionAndExecutionStatus() {
        AtomicReference<ConnectionLog> captured = new AtomicReference<>();
        ConnectionLogger logger = new ConnectionLogger(log -> captured.set(log));
        AccessControlService.AccessDecision decision =
                new AccessControlService.AccessDecision(
                        AccessRule.Action.BLOCK,
                        AccessControlService.DEFAULT_DENY,
                        null);

        assertTrue(logger.log(REQUEST, decision));

        ConnectionLog log = captured.get();
        assertEquals(AccessRule.Action.BLOCK, log.decision());
        assertEquals(ConnectionLog.ExecutionStatus.BLOCKED, log.executionStatus());
        assertNull(log.matchedRuleId());
        assertEquals(AccessControlService.DEFAULT_DENY, log.reasonCode());
    }

    @Test
    void logsResolvedDeviceNameAndMacAddress() {
        AtomicReference<ConnectionLog> captured = new AtomicReference<>();
        ConnectionLogger logger = new ConnectionLogger(
                log -> captured.set(log),
                ip -> new ClientDeviceInfo("iQOO-Z9", "AA:1D:9B:ED:17:59"));
        AccessControlService.AccessDecision decision =
                new AccessControlService.AccessDecision(
                        AccessRule.Action.ALLOW,
                        AccessControlService.RULE_MATCH,
                        rule(107, AccessRule.Action.ALLOW));

        assertTrue(logger.log(REQUEST, decision));

        ConnectionLog log = captured.get();
        assertEquals("10.0.0.5", log.clientIp());
        assertEquals("iQOO-Z9", log.deviceName());
        assertEquals("AA:1D:9B:ED:17:59", log.macAddress());
    }

    @Test
    void deviceResolverFailureStillPersistsLogWithoutDeviceInfo() {
        AtomicReference<ConnectionLog> captured = new AtomicReference<>();
        ConnectionLogger logger = new ConnectionLogger(
                log -> captured.set(log),
                ip -> {
                    throw new IllegalStateException("resolver failure");
                });
        AccessControlService.AccessDecision decision =
                new AccessControlService.AccessDecision(
                        AccessRule.Action.ALLOW,
                        AccessControlService.RULE_MATCH,
                        rule(108, AccessRule.Action.ALLOW));

        assertTrue(logger.log(REQUEST, decision));

        ConnectionLog log = captured.get();
        assertNotNull(log);
        assertEquals("10.0.0.5", log.clientIp());
        assertNull(log.deviceName());
        assertNull(log.macAddress());
    }

    @Test
    void supportsCustomExecutionStatusAndErrorMessage() {
        AtomicReference<ConnectionLog> captured = new AtomicReference<>();
        ConnectionLogger logger = new ConnectionLogger(log -> captured.set(log));
        AccessControlService.AccessDecision decision =
                new AccessControlService.AccessDecision(
                        AccessRule.Action.ALLOW,
                        AccessControlService.RULE_MATCH,
                        rule(102, AccessRule.Action.ALLOW));

        assertTrue(logger.log(
                REQUEST,
                decision,
                ConnectionLog.ExecutionStatus.ERROR,
                "upstream connection failed"));

        assertEquals(ConnectionLog.ExecutionStatus.ERROR,
                captured.get().executionStatus());
        assertEquals("upstream connection failed", captured.get().errorMessage());
    }

    @Test
    void fallsBackToUserAgentDeviceNameAndRemembersItPerClientIp() {
        java.util.List<ConnectionLog> captured = new java.util.ArrayList<>();
        ConnectionLogger logger = new ConnectionLogger(
                captured::add,
                ip -> ClientDeviceInfo.EMPTY);
        AccessControlService.AccessDecision decision =
                new AccessControlService.AccessDecision(
                        AccessRule.Action.ALLOW,
                        AccessControlService.RULE_MATCH,
                        rule(104, AccessRule.Action.ALLOW));

        assertTrue(logger.log(
                REQUEST, decision, ConnectionLog.ExecutionStatus.CONNECTED,
                null, "V2405A"));
        assertEquals("V2405A", captured.get(0).deviceName());

        assertTrue(logger.log(
                REQUEST, decision, ConnectionLog.ExecutionStatus.CONNECTED,
                null, null));
        assertEquals("V2405A", captured.get(1).deviceName());
    }

    @Test
    void resolvedDeviceNameTakesPrecedenceOverUserAgentHint() {
        AtomicReference<ConnectionLog> captured = new AtomicReference<>();
        ConnectionLogger logger = new ConnectionLogger(
                log -> captured.set(log),
                ip -> new ClientDeviceInfo("iQOO-Z9", null));
        AccessControlService.AccessDecision decision =
                new AccessControlService.AccessDecision(
                        AccessRule.Action.ALLOW,
                        AccessControlService.RULE_MATCH,
                        rule(105, AccessRule.Action.ALLOW));

        assertTrue(logger.log(
                REQUEST, decision, ConnectionLog.ExecutionStatus.CONNECTED,
                null, "V2405A"));
        assertEquals("iQOO-Z9", captured.get().deviceName());
    }

    @Test
    void supportsMissingDestinationIp() {
        AtomicReference<ConnectionLog> captured = new AtomicReference<>();
        ConnectionLogger logger = new ConnectionLogger(log -> captured.set(log));
        AccessControlService.AccessRequest request =
                new AccessControlService.AccessRequest(
                        "10.0.0.5", "example.com", null, 80, "HTTP");
        AccessControlService.AccessDecision decision =
                new AccessControlService.AccessDecision(
                        AccessRule.Action.ALLOW,
                        AccessControlService.RULE_MATCH,
                        rule(103, AccessRule.Action.ALLOW));

        assertTrue(logger.log(request, decision));
        assertEquals("example.com", captured.get().target());
    }

    @Test
    void repositoryFailureIsReportedWithoutThrowing() {
        ConnectionLogger logger = new ConnectionLogger(log -> {
            throw new SQLException("database unavailable", "08001");
        });
        AccessControlService.AccessDecision decision =
                new AccessControlService.AccessDecision(
                        AccessRule.Action.ALLOW,
                        AccessControlService.RULE_MATCH,
                        null);

        assertFalse(logger.log(REQUEST, decision));
        assertEquals(AccessRule.Action.ALLOW, decision.action());
        assertEquals(AccessControlService.RULE_MATCH, decision.reason());
    }

    private static AccessRule rule(long id, AccessRule.Action action) {
        return new AccessRule(id, null, null, null, null,
                action, 10, true);
    }
}
