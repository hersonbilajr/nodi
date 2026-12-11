CREATE EXTENSION IF NOT EXISTS postgis;
CREATE TABLE users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    phone varchar(16) NOT NULL UNIQUE,
    display_name varchar(80) NOT NULL DEFAULT 'Passageiro'
);
CREATE TABLE user_roles (
    user_id uuid REFERENCES users ON DELETE CASCADE,
    role text CHECK (role IN ('PASSENGER','DRIVER','ADMIN')),
    PRIMARY KEY (user_id,role)
);
CREATE TABLE otp_challenges (
    phone varchar(16) PRIMARY KEY,
    id uuid NOT NULL UNIQUE,
    code_hash text NOT NULL,
    expires_at timestamptz NOT NULL,
    attempts integer NOT NULL DEFAULT 0,
    consumed boolean NOT NULL DEFAULT false,
    window_start timestamptz NOT NULL,
    sends integer NOT NULL
);
CREATE TABLE refresh_sessions (
    token_hash text PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    expires_at timestamptz NOT NULL
);
CREATE INDEX sessions_by_user ON refresh_sessions(user_id);
