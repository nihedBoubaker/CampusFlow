-- CampusFlow - Initialisation MySQL 8
-- Une base par microservice metier (aucune jointure JPA inter-services).
-- Script idempotent : peut etre rejoue sans erreur.

CREATE DATABASE IF NOT EXISTS campusflow_auth CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS campusflow_student CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS campusflow_professor CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS campusflow_academic CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS campusflow_attendance CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS campusflow_justification CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS campusflow_notification CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS campusflow_report CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

GRANT ALL PRIVILEGES ON `campusflow\_%`.* TO 'campusflow'@'%';
GRANT ALL PRIVILEGES ON `campusflow\_%`.* TO 'campusflow'@'localhost';

FLUSH PRIVILEGES;
