package com.networkproxy.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DeviceAliasRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public DeviceAliasRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void upsert(String clientIp, String displayName) {
        jdbc.update("""
                        INSERT INTO DeviceAliases (ClientIp, DisplayName, UpdatedAt)
                        VALUES (:clientIp, :displayName, UTC_TIMESTAMP(3))
                        ON DUPLICATE KEY UPDATE
                            DisplayName = :displayName,
                            UpdatedAt = UTC_TIMESTAMP(3)
                        """,
                new MapSqlParameterSource()
                        .addValue("clientIp", clientIp)
                        .addValue("displayName", displayName));
    }

    public int delete(String clientIp) {
        return jdbc.update(
                "DELETE FROM DeviceAliases WHERE ClientIp = :clientIp",
                new MapSqlParameterSource("clientIp", clientIp));
    }
}
