-- Create indexes for NetworkProxyDB (MySQL 8.0 compatible, idempotent)
-- MySQL 8.0 does NOT support CREATE INDEX IF NOT EXISTS (that is MariaDB syntax),
-- so each index is only created when it does not already exist.
USE NetworkProxyDB;

-- Index for AccessRules: enabled rules with priority
SET @index_exists := (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'AccessRules'
      AND index_name = 'IX_AccessRules_Enabled_Priority'
);
SET @sql := IF(@index_exists = 0,
    'CREATE INDEX IX_AccessRules_Enabled_Priority ON AccessRules (IsEnabled, Priority DESC, RuleId ASC)',
    'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Index for ConnectionLogs: query by time
SET @index_exists := (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'ConnectionLogs'
      AND index_name = 'IX_ConnectionLogs_OccurredAt'
);
SET @sql := IF(@index_exists = 0,
    'CREATE INDEX IX_ConnectionLogs_OccurredAt ON ConnectionLogs (OccurredAt DESC, LogId DESC)',
    'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Index for ConnectionLogs: query by client IP and time
SET @index_exists := (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'ConnectionLogs'
      AND index_name = 'IX_ConnectionLogs_ClientIp_OccurredAt'
);
SET @sql := IF(@index_exists = 0,
    'CREATE INDEX IX_ConnectionLogs_ClientIp_OccurredAt ON ConnectionLogs (ClientIp, OccurredAt DESC)',
    'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Index for ConnectionLogs: query by decision (ALLOW/BLOCK) and time
SET @index_exists := (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'ConnectionLogs'
      AND index_name = 'IX_ConnectionLogs_Decision_OccurredAt'
);
SET @sql := IF(@index_exists = 0,
    'CREATE INDEX IX_ConnectionLogs_Decision_OccurredAt ON ConnectionLogs (Decision, OccurredAt DESC)',
    'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Index for AdminAuditLogs: query by time
SET @index_exists := (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'AdminAuditLogs'
      AND index_name = 'IX_AdminAuditLogs_CreatedAt'
);
SET @sql := IF(@index_exists = 0,
    'CREATE INDEX IX_AdminAuditLogs_CreatedAt ON AdminAuditLogs (CreatedAt DESC, AuditId DESC)',
    'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Index for AdminAuditLogs: query by user and time
SET @index_exists := (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'AdminAuditLogs'
      AND index_name = 'IX_AdminAuditLogs_UserId_CreatedAt'
);
SET @sql := IF(@index_exists = 0,
    'CREATE INDEX IX_AdminAuditLogs_UserId_CreatedAt ON AdminAuditLogs (UserId, CreatedAt DESC)',
    'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
