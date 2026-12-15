ALTER TABLE users ADD COLUMN suspended boolean NOT NULL DEFAULT false;
CREATE TABLE vehicles (
    owner_id uuid PRIMARY KEY REFERENCES users,
    plate varchar(16) NOT NULL,
    category text NOT NULL REFERENCES categories,
    state text NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','APPROVED','REJECTED')),
    revision uuid UNIQUE NOT NULL DEFAULT gen_random_uuid(),
    submitted timestamptz NOT NULL DEFAULT clock_timestamp(),
    reviewed_by uuid REFERENCES users,
    reviewed_at timestamptz,
    reason varchar(250)
);
CREATE UNIQUE INDEX approved_plate ON vehicles(plate) WHERE state='APPROVED';
CREATE TABLE driver_documents (
    owner_id uuid REFERENCES vehicles,
    kind text CHECK(kind IN ('BI','LICENCE','REGISTRATION','PHOTO')),
    encrypted bytea NOT NULL,
    PRIMARY KEY(owner_id,kind)
);
CREATE TABLE promotions (
    code varchar(20) PRIMARY KEY,
    percent int NOT NULL CHECK(percent BETWEEN 1 AND 90),
    enabled boolean NOT NULL,
    until_date date NOT NULL
);
CREATE TABLE reports (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    trip_id uuid NOT NULL REFERENCES trips,
    author uuid NOT NULL REFERENCES users,
    message varchar(800) NOT NULL,
    created timestamptz NOT NULL DEFAULT now(),
    resolution varchar(500),
    handled_by uuid REFERENCES users,
    handled_at timestamptz,
    UNIQUE(trip_id,author)
);
CREATE TABLE admin_actions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor uuid NOT NULL REFERENCES users,
    action text NOT NULL,
    target text NOT NULL,
    created timestamptz NOT NULL DEFAULT now()
);
