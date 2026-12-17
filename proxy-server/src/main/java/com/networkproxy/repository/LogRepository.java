package com.networkproxy.repository;

import com.networkproxy.config.DatabaseConfig;
import com.networkproxy.logging.ConnectionLog;
import com.networkproxy.logging.ConnectionLogWriter;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public final class LogRepository implements ConnectionLogWriter {
    private static final String INSERT_SQL = """
            INSERT INTO ConnectionLogs
                (OccurredAt, ClientIp, DeviceName, MacAddress, Target, TargetPort,
                 Protocol, Decision, MatchedRuleId, ReasonCode, ExecutionStatus, ErrorMessage)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
    private final SqlServerConnectionFactory connectionFactory;
    public LogRepository(DatabaseConfig config) {
        this(new SqlServerConnectionFactory(config));
    }
    public LogRepository(SqlServerConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }
    public void insert(ConnectionLog log) throws SQLException {
        try (Connection connection = connectionFactory.openConnection();
             PreparedStatement statement = connection.prepareStatement(INSERT_SQL)) {
            statement.setObject(1, log.occurredAtUtc());
            statement.setString(2, log.clientIp());
            statement.setString(3, log.deviceName());
            statement.setString(4, log.macAddress());
            statement.setString(5, log.target());
            statement.setInt(6, log.targetPort());
            statement.setString(7, log.protocol());
            statement.setString(8, log.decision().name());
            if (log.matchedRuleId() == null) {
                statement.setNull(9, java.sql.Types.BIGINT);
            } else {
                statement.setLong(9, log.matchedRuleId());
            }
            statement.setString(10, log.reasonCode());
            statement.setString(11, log.executionStatus().name());
            statement.setString(12, log.errorMessage());
            statement.executeUpdate();
        }
    }
}
