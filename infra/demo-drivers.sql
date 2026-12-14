-- Local OTP profile only. Never run against a production database.
BEGIN;
INSERT INTO users(phone,display_name) VALUES
    ('+258840000002','Ana Demo'), ('+258840000003','Luís Demo')
    ON CONFLICT (phone) DO NOTHING;
INSERT INTO user_roles(user_id,role)
    SELECT id,'DRIVER' FROM users WHERE phone IN ('+258840000002','+258840000003')
    ON CONFLICT DO NOTHING;
INSERT INTO drivers(user_id,category,approved)
    SELECT id,'STANDARD',true FROM users WHERE phone IN ('+258840000002','+258840000003')
    ON CONFLICT (user_id) DO UPDATE SET approved=true,category='STANDARD';
COMMIT;

-- Local dashboard for the Stage 4 emergency simulation.
INSERT INTO users(phone,display_name) VALUES ('+258840000004','Admin Demo') ON CONFLICT DO NOTHING;
INSERT INTO user_roles(user_id,role) SELECT id,'ADMIN' FROM users WHERE phone='+258840000004' ON CONFLICT DO NOTHING;
