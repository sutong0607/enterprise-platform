-- Stage 15-3: create the isolated demo database and grant the app account access.
-- Run with a MySQL administrator account (for example root on the local Homebrew server).
-- This script never touches enterprise_platform. Adjust the account host if your MySQL
-- server is not localhost (the local .env DB_USER=app connects from 127.0.0.1).
CREATE DATABASE IF NOT EXISTS enterprise_platform_demo
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

GRANT ALL PRIVILEGES ON enterprise_platform_demo.* TO 'app'@'localhost';
FLUSH PRIVILEGES;

SHOW DATABASES LIKE 'enterprise_platform_demo';
SHOW GRANTS FOR 'app'@'localhost';
