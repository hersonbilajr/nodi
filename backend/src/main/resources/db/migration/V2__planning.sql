CREATE TABLE favorites (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    label varchar(100) NOT NULL CHECK (btrim(label) <> ''),
    location geometry(Point,4326) NOT NULL,
    UNIQUE (user_id, location)
);

CREATE TABLE categories (
    code text PRIMARY KEY,
    name text NOT NULL UNIQUE,
    enabled boolean NOT NULL DEFAULT true
);
INSERT INTO categories (code,name) VALUES
    ('MOTO','Nodi Moto'), ('STANDARD','Nodi Standard'), ('COMFORT','Nodi Conforto');

CREATE TABLE zones (
    id serial PRIMARY KEY,
    name text NOT NULL,
    boundary geometry(Polygon,4326) NOT NULL,
    priority integer NOT NULL DEFAULT 0
);
-- Development envelope, not an administrative boundary.
INSERT INTO zones(name,boundary) VALUES
    ('Maputo e Matola', ST_MakeEnvelope(32.32,-26.08,32.77,-25.72,4326));

CREATE TABLE fares (
    id serial PRIMARY KEY,
    category text NOT NULL REFERENCES categories,
    zone_id integer NOT NULL REFERENCES zones,
    base_cents integer NOT NULL CHECK (base_cents >= 0),
    km_cents integer NOT NULL CHECK (km_cents >= 0),
    minute_cents integer NOT NULL CHECK (minute_cents >= 0),
    minimum_cents integer NOT NULL CHECK (minimum_cents >= 0),
    multiplier numeric(5,2) NOT NULL DEFAULT 1 CHECK (multiplier > 0),
    start_hour smallint NOT NULL DEFAULT 0 CHECK (start_hour BETWEEN 0 AND 23),
    end_hour smallint NOT NULL DEFAULT 24 CHECK (end_hour BETWEEN 1 AND 24),
    CHECK (start_hour < end_hour),
    UNIQUE(category,zone_id,start_hour)
);
-- Illustrative prices in MZN cents. Narrower time bands override the daily rate.
INSERT INTO fares(category,zone_id,base_cents,km_cents,minute_cents,minimum_cents) VALUES
    ('MOTO',1,2000,1000,150,5000),
    ('STANDARD',1,4000,1800,250,10000),
    ('COMFORT',1,6500,2400,350,15000);

CREATE TABLE quotes (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    fare_id integer NOT NULL REFERENCES fares,
    fare_snapshot jsonb NOT NULL,
    origin geometry(Point,4326) NOT NULL,
    destination geometry(Point,4326) NOT NULL,
    distance_m integer NOT NULL CHECK (distance_m > 0),
    duration_s integer NOT NULL CHECK (duration_s > 0),
    total_cents bigint NOT NULL CHECK (total_cents >= 0),
    expires_at timestamptz NOT NULL
);
CREATE INDEX quotes_by_user ON quotes(user_id,expires_at);
