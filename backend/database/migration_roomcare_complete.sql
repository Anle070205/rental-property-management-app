-- Migration: Complete RoomCare Schema Sync (MAINTENANCE status & GuestStay front/back CCCD image columns)
-- Safe & idempotent for MySQL 8
use RoomCare;
ALTER TABLE rooms
    MODIFY COLUMN status VARCHAR(20) NOT NULL DEFAULT 'VACANT';

ALTER TABLE tenants
    MODIFY COLUMN identity_number VARCHAR(20) NULL;

SET @col_front := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'guest_stays' AND COLUMN_NAME = 'front_image_url'
);
SET @sql_front := IF(@col_front = 0,
    'ALTER TABLE guest_stays ADD COLUMN front_image_url VARCHAR(500) NULL AFTER qr_verified',
    'SELECT 1');
PREPARE stmt_front FROM @sql_front;
EXECUTE stmt_front;
DEALLOCATE PREPARE stmt_front;

SET @col_back := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'guest_stays' AND COLUMN_NAME = 'back_image_url'
);
SET @sql_back := IF(@col_back = 0,
    'ALTER TABLE guest_stays ADD COLUMN back_image_url VARCHAR(500) NULL AFTER front_image_url',
    'SELECT 1');
PREPARE stmt_back FROM @sql_back;
EXECUTE stmt_back;
DEALLOCATE PREPARE stmt_back;

SET @col_chip := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'guest_stays' AND COLUMN_NAME = 'chip_verified'
);
SET @sql_chip := IF(@col_chip = 0,
    'ALTER TABLE guest_stays ADD COLUMN chip_verified BOOLEAN NOT NULL DEFAULT FALSE AFTER qr_verified',
    'SELECT 1');
PREPARE stmt_chip FROM @sql_chip;
EXECUTE stmt_chip;
DEALLOCATE PREPARE stmt_chip;

SET @col_addr := (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'guest_stays' AND COLUMN_NAME = 'guest_address'
);
SET @sql_addr := IF(@col_addr = 0,
    'ALTER TABLE guest_stays ADD COLUMN guest_address VARCHAR(300) NULL AFTER back_image_url',
    'SELECT 1');
PREPARE stmt_addr FROM @sql_addr;
EXECUTE stmt_addr;
DEALLOCATE PREPARE stmt_addr;
