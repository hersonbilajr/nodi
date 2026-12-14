ALTER TABLE trips DROP CONSTRAINT trips_status_check;
ALTER TABLE trips ADD CONSTRAINT trips_status_check CHECK
  (status IN ('REQUESTED','SEARCHING','ACCEPTED','DRIVER_ARRIVING','ARRIVED','IN_PROGRESS','COMPLETED','CANCELLED'));
DROP INDEX one_active_passenger;
DROP INDEX one_active_driver;
CREATE UNIQUE INDEX one_active_passenger ON trips(passenger_id) WHERE status NOT IN ('COMPLETED','CANCELLED');
CREATE UNIQUE INDEX one_active_driver ON trips(driver_id) WHERE status NOT IN ('COMPLETED','CANCELLED');
ALTER TABLE trips ADD COLUMN cancellation_cents int NOT NULL DEFAULT 0 CHECK(cancellation_cents>=0);
ALTER TABLE fares ADD COLUMN cancellation_cents int NOT NULL DEFAULT 0 CHECK(cancellation_cents>=0);
UPDATE fares SET cancellation_cents=2000 WHERE zone_id=1;

ALTER TABLE trip_events ADD COLUMN kind text NOT NULL DEFAULT 'trip.status_changed',
  ADD COLUMN actor uuid REFERENCES users,
  ADD COLUMN nonce uuid,
  ADD COLUMN message varchar(500),
  ADD COLUMN lat double precision,
  ADD COLUMN lon double precision,
  ADD COLUMN observed_at timestamptz,
  ADD COLUMN eta_seconds int,
  ADD UNIQUE (trip_id,actor,nonce);
CREATE INDEX trip_cursor ON trip_events(trip_id,id);
CREATE INDEX recent_position ON trip_events(trip_id,observed_at DESC) WHERE kind='driver.location';
CREATE TABLE trip_shares (
    trip_id uuid PRIMARY KEY REFERENCES trips,
    token_hash text UNIQUE NOT NULL,
    expires_at timestamptz NOT NULL
);
CREATE TABLE sos_events (
    event_id bigint PRIMARY KEY REFERENCES trip_events,
    acknowledged_at timestamptz,
    acknowledged_by uuid REFERENCES users
);

-- Store only notification metadata. Clients fetch authorised content by cursor.
CREATE TABLE live_outbox (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipient uuid NOT NULL,
    trip_id uuid NOT NULL,
    kind text NOT NULL
);
CREATE FUNCTION enqueue_live() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE topic text;
BEGIN
    IF TG_TABLE_NAME='trip_offers' THEN
        INSERT INTO live_outbox(recipient,trip_id,kind) VALUES (NEW.driver_id,NEW.trip_id,'trip.offer');
    ELSE
        topic := CASE WHEN NEW.kind<>'trip.status_changed' THEN NEW.kind
                      WHEN NEW.status='REQUESTED' THEN 'trip.requested'
                      WHEN NEW.status='ACCEPTED' THEN 'trip.accepted'
                      ELSE NEW.kind END;
        INSERT INTO live_outbox(recipient,trip_id,kind)
          SELECT unnest(ARRAY[passenger_id,driver_id]),NEW.trip_id,topic FROM trips
          WHERE id=NEW.trip_id AND driver_id IS NOT NULL;
        INSERT INTO live_outbox(recipient,trip_id,kind)
          SELECT passenger_id,NEW.trip_id,topic FROM trips WHERE id=NEW.trip_id AND driver_id IS NULL;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER notify_trip AFTER INSERT ON trip_events FOR EACH ROW EXECUTE FUNCTION enqueue_live();
CREATE TRIGGER notify_offer AFTER INSERT OR UPDATE OF status ON trip_offers FOR EACH ROW EXECUTE FUNCTION enqueue_live();
