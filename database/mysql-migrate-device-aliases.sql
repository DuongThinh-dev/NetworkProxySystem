-- Add manual device naming table (MySQL 8.0 compatible, idempotent).
-- Run this once against an existing NetworkProxyDB database. Fresh installs
-- receive this table from mysql-create-tables.sql.
USE NetworkProxyDB;

CREATE TABLE IF NOT EXISTS DeviceAliases
(
    ClientIp    VARCHAR(45) NOT NULL,
    DisplayName VARCHAR(128) NOT NULL,
    UpdatedAt   TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),

    PRIMARY KEY (ClientIp)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
