package com.networkproxy.repository;

import com.networkproxy.dto.ClientSummary;
import com.networkproxy.dto.PageResponse;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

@Repository
public class ClientRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ClientRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public PageResponse<ClientSummary> findPage(String q, int page, int size) {
        String normalizedQuery = q == null ? null : q.trim();
        boolean hasQuery = normalizedQuery != null && !normalizedQuery.isEmpty();
        MapSqlParameterSource params = new MapSqlParameterSource();

        String countSql = """
                SELECT COUNT(DISTINCT c.ClientIp)
                FROM ConnectionLogs c
                LEFT JOIN DeviceAliases a ON a.ClientIp = c.ClientIp
                """;
        if (hasQuery) {
            countSql += """
                     WHERE c.ClientIp LIKE :q
                        OR a.DisplayName LIKE :q
                        OR COALESCE(a.DisplayName, c.DeviceName) LIKE :q
                        OR c.MacAddress LIKE :q
                    """;
            params.addValue("q", "%" + normalizedQuery + "%");
        }
        Long totalValue = jdbc.queryForObject(countSql, params, Long.class);
        long total = totalValue == null ? 0 : totalValue;

        params.addValue("offset", page * size);
        params.addValue("size", size);

        StringBuilder sql = new StringBuilder("""
                SELECT c.ClientIp,
                       c.TotalRequests,
                       c.Allowed,
                       c.Blocked,
                       c.Errors,
                       c.LastSeen,
                       COALESCE(a.DisplayName, (SELECT latest.DeviceName
                        FROM ConnectionLogs latest
                        WHERE latest.ClientIp = c.ClientIp
                          AND latest.DeviceName IS NOT NULL
                          AND latest.DeviceName <> ''
                        ORDER BY latest.OccurredAt DESC, latest.LogId DESC
                        LIMIT 1)) AS DeviceName,
                       a.DisplayName AS ManualAlias,
                       (SELECT latest.MacAddress
                        FROM ConnectionLogs latest
                        WHERE latest.ClientIp = c.ClientIp
                          AND latest.MacAddress IS NOT NULL
                          AND latest.MacAddress <> ''
                        ORDER BY latest.OccurredAt DESC, latest.LogId DESC
                        LIMIT 1) AS MacAddress
                FROM (
                    SELECT ClientIp,
                           COUNT(*) AS TotalRequests,
                           SUM(CASE WHEN Decision = 'ALLOW' THEN 1 ELSE 0 END) AS Allowed,
                           SUM(CASE WHEN Decision = 'BLOCK' THEN 1 ELSE 0 END) AS Blocked,
                           SUM(CASE WHEN ExecutionStatus = 'ERROR' THEN 1 ELSE 0 END) AS Errors,
                           MAX(OccurredAt) AS LastSeen
                    FROM ConnectionLogs
                    GROUP BY ClientIp
                ) c
                LEFT JOIN DeviceAliases a ON a.ClientIp = c.ClientIp
                """);
        if (hasQuery) {
            sql.append("""
                    WHERE c.ClientIp LIKE :q
                       OR a.DisplayName LIKE :q
                       OR EXISTS (
                           SELECT 1
                           FROM ConnectionLogs filtered
                           WHERE filtered.ClientIp = c.ClientIp
                             AND (COALESCE(a.DisplayName, filtered.DeviceName) LIKE :q
                                  OR filtered.MacAddress LIKE :q)
                       )
                    """);
        }
        sql.append(" ORDER BY c.LastSeen DESC, c.ClientIp ASC"
                + " LIMIT :size OFFSET :offset");

        List<ClientSummary> content = jdbc.query(sql.toString(), params, (rs, rowNum) ->
                new ClientSummary(
                        rs.getString("ClientIp"),
                        rs.getString("DeviceName"),
                        rs.getString("ManualAlias"),
                        rs.getString("MacAddress"),
                        rs.getLong("TotalRequests"),
                        rs.getLong("Allowed"),
                        rs.getLong("Blocked"),
                        rs.getLong("Errors"),
                        toInstant(rs.getTimestamp("LastSeen"))));

        return PageResponse.of(content, page, size, total);
    }

    public boolean existsClientIp(String clientIp) {
        Long value = jdbc.queryForObject("""
                        SELECT COUNT(*)
                        FROM ConnectionLogs
                        WHERE ClientIp = :clientIp
                        """,
                new MapSqlParameterSource("clientIp", clientIp),
                Long.class);
        return value != null && value > 0;
    }

    public long countDistinct() {
        Long value = jdbc.queryForObject("""
                        SELECT COUNT(*)
                        FROM (SELECT DISTINCT ClientIp FROM ConnectionLogs) clients
                        """,
                new MapSqlParameterSource(),
                Long.class);
        return value == null ? 0 : value;
    }

    private static Instant toInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
