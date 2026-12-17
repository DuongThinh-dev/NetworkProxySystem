-- Add device identification columns to ConnectionLogs (MySQL 8.0 compatible, idempotent).
-- Run this once against an existing NetworkProxyDB database. Fresh installs already
-- receive these columns from mysql-create-tables.sql.
USE NetworkProxyDB;

SET @column_exists := (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'ConnectionLogs'
      AND column_name = 'DeviceName'
);
SET @sql := IF(@column_exists = 0,
    'ALTER TABLE ConnectionLogs ADD COLUMN DeviceName VARCHAR(128) NULL AFTER ClientIp',
    'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @column_exists := (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'ConnectionLogs'
      AND column_name = 'MacAddress'
);
SET @sql := IF(@column_exists = 0,
    'ALTER TABLE ConnectionLogs ADD COLUMN MacAddress VARCHAR(32) NULL AFTER DeviceName',
    'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
