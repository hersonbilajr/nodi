CREATE TABLE payments (
    trip_id uuid PRIMARY KEY REFERENCES trips,
    reference uuid UNIQUE NOT NULL DEFAULT gen_random_uuid(),
    method text NOT NULL CHECK(method IN ('CASH','MPESA','EMOLA')),
    gross bigint NOT NULL CHECK(gross > 0),
    commission bigint NOT NULL CHECK(commission BETWEEN 0 AND gross),
    sandbox boolean NOT NULL,
    paid_at timestamptz,
    CHECK (sandbox = (method <> 'CASH'))
);
-- Ledger entries are derived from the single settlement, never incremented on retry.
CREATE VIEW driver_ledger AS
SELECT driver_id, trip_id, paid_at, method, sandbox, gross, commission,
       gross - commission AS net,
       CASE WHEN method='CASH' THEN -commission ELSE gross - commission END AS delta
FROM payments JOIN trips ON trips.id=trip_id WHERE paid_at IS NOT NULL;

CREATE TABLE ratings (
    trip_id uuid REFERENCES trips,
    author uuid REFERENCES users,
    recipient uuid NOT NULL REFERENCES users,
    stars smallint NOT NULL CHECK(stars BETWEEN 1 AND 5),
    PRIMARY KEY(trip_id,author),
    CHECK(author<>recipient)
);
CREATE INDEX rating_recipient ON ratings(recipient);
CREATE INDEX passenger_history ON trips(passenger_id,created_at DESC);
CREATE INDEX driver_history ON trips(driver_id,created_at DESC);

CREATE TABLE push_devices (
    token text PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    registered timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX device_owner ON push_devices(owner_id);
CREATE TABLE push_jobs (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    token text NOT NULL REFERENCES push_devices ON DELETE CASCADE,
    owner_id uuid NOT NULL,
    offer_id uuid REFERENCES trip_offers,
    expires timestamptz NOT NULL,
    attempts int NOT NULL DEFAULT 0,
    available timestamptz NOT NULL DEFAULT now()
);
CREATE FUNCTION queue_push() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME='trip_offers' THEN
        INSERT INTO push_jobs(token,owner_id,offer_id,expires)
        SELECT token,owner_id,NEW.id,NEW.expires_at FROM push_devices WHERE owner_id=NEW.driver_id;
    ELSIF NEW.kind='trip.status_changed' THEN
        INSERT INTO push_jobs(token,owner_id,expires)
        SELECT token,owner_id,now()+interval '2 minutes' FROM push_devices
        JOIN trips t ON t.id=NEW.trip_id AND owner_id IN(t.passenger_id,t.driver_id);
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER push_offer AFTER INSERT ON trip_offers FOR EACH ROW EXECUTE FUNCTION queue_push();
CREATE TRIGGER push_status AFTER INSERT ON trip_events FOR EACH ROW EXECUTE FUNCTION queue_push();
