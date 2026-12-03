-- Run this in MySQL Workbench using a local MySQL Server connection.
CREATE DATABASE IF NOT EXISTS water_level_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
-- Spring Boot creates the water_record and prediction_log tables automatically (JPA ddl-auto=update).
USE water_level_db;
