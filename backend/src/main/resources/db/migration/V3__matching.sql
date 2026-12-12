CREATE TABLE drivers (
    user_id uuid PRIMARY KEY REFERENCES users,
    category text NOT NULL REFERENCES categories,
    approved boolean NOT NULL DEFAULT false,
    rating numeric(3,2) NOT NULL DEFAULT 5 CHECK (rating BETWEEN 0 AND 5),
    offered integer NOT NULL DEFAULT 0 CHECK (offered >= 0),
    accepted integer NOT NULL DEFAULT 0 CHECK (accepted BETWEEN 0 AND offered)
);

CREATE TABLE trips (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    passenger_id uuid NOT NULL REFERENCES users,
    driver_id uuid REFERENCES drivers,
    quote_id uuid UNIQUE NOT NULL REFERENCES quotes,
    request_key uuid NOT NULL,
    status text NOT NULL CHECK (status IN ('REQUESTED','SEARCHING','ACCEPTED','CANCELLED')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(passenger_id,request_key),
    CHECK (passenger_id <> driver_id)
);
CREATE UNIQUE INDEX one_active_passenger ON trips(passenger_id) WHERE status <> 'CANCELLED';
CREATE UNIQUE INDEX one_active_driver ON trips(driver_id) WHERE status = 'ACCEPTED';

CREATE TABLE trip_events (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    trip_id uuid NOT NULL REFERENCES trips,
    status text NOT NULL,
    reason text,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE trip_offers (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    trip_id uuid NOT NULL REFERENCES trips,
    driver_id uuid NOT NULL REFERENCES drivers,
    eta_seconds int NOT NULL CHECK (eta_seconds >= 0),
    status text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','ACCEPTED','DECLINED','EXPIRED')),
    expires_at timestamptz NOT NULL DEFAULT clock_timestamp() + interval '15 seconds',
    UNIQUE(trip_id,driver_id)
);
CREATE UNIQUE INDEX one_pending_trip ON trip_offers(trip_id) WHERE status='PENDING';
CREATE UNIQUE INDEX one_pending_driver ON trip_offers(driver_id) WHERE status='PENDING';
