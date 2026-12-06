-- ============================================================
-- Laboratory 8 - authentication and role-based access control
--
-- `password_hash` stores BCrypt hashes, never plaintext. Roles are
-- constrained to the two values the API understands.
--
-- Seed passwords (local lab only):
--   admin / admin123   -> ADMIN
--   clerk / clerk123   -> CLERK
-- Each hash is salted; regenerate with BCrypt 10 if the passwords
-- change. The application verifies with at.favre.lib bcrypt.
-- ============================================================

CREATE TABLE users (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    username      VARCHAR(100) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT users_username_unique UNIQUE (username),
    CONSTRAINT users_role_check CHECK (role IN ('ADMIN', 'CLERK'))
);

INSERT INTO users (id, username, password_hash, role) VALUES
    ('a0000000-0000-4000-8000-000000000001', 'admin',
     '$2a$10$CAvr.QYgkA11Cg59KaQVf.gnxaeANcX5yfgwJDp6YSpzYShmB8LPa', 'ADMIN'),
    ('a0000000-0000-4000-8000-000000000002', 'clerk',
     '$2a$10$sFeOLG49SXF7E8dt4ZuPq.kDbKBzEjhsnT5dnXNG4orwtq23.dOBi', 'CLERK');
