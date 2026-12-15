CREATE TABLE deployment_mode (
    singleton boolean PRIMARY KEY DEFAULT true CHECK(singleton),
    mode text NOT NULL CHECK(mode IN ('local','production'))
);
-- Upgraded pilot databases must never be exposed through the public profile.
INSERT INTO deployment_mode(mode)
SELECT 'local' WHERE EXISTS (SELECT FROM users) OR EXISTS (SELECT FROM otp_challenges);
CREATE INDEX open_sos ON sos_events(event_id) WHERE acknowledged_at IS NULL;
CREATE INDEX open_payments ON payments(trip_id) WHERE paid_at IS NULL;
