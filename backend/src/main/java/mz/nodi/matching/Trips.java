package mz.nodi.matching;

import java.util.*;
import java.time.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
class Trips {
    private final JdbcClient db;
    private final Proximity geo;

    Trips(JdbcClient db, Proximity geo) { this.db=db; this.geo=geo; }
    record Request(@NotNull UUID quoteId,@NotNull UUID requestKey) {}
    record Ping(@NotNull @DecimalMin("-26.08") @DecimalMax("-25.72") Double lat,
                @NotNull @DecimalMin("32.32") @DecimalMax("32.77") Double lon,
                @NotNull Instant observedAt) {}
    record Snapshot(UUID id,UUID quoteId,String status,String category,long totalCents,
                    String driverName,Integer etaSeconds) {}
    record Offer(UUID id,Instant expiresAt,int etaSeconds,long totalCents,int meters,
                 double pickupLat,double pickupLon,double destinationLat,double destinationLon) {}
    record DriverState(String category,boolean online,Offer offer,Snapshot trip) {}

    private static UUID user(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    private static ResponseStatusException error(HttpStatus status) { return new ResponseStatusException(status); }

    private Snapshot view(UUID id) {
        return db.sql("""
            SELECT t.id,t.quote_id,t.status,q.fare_snapshot->>'category',q.total_cents,u.display_name,o.eta_seconds
            FROM trips t JOIN quotes q ON q.id=t.quote_id
            LEFT JOIN users u ON u.id=t.driver_id
            LEFT JOIN trip_offers o ON o.trip_id=t.id AND o.status='ACCEPTED'
            WHERE t.id=?
            """).param(id).query((r,i)->new Snapshot(id,r.getObject(2,UUID.class),r.getString(3),
                r.getString(4),r.getLong(5),r.getString(6),r.getObject(7,Integer.class))).single();
    }

    @PostMapping("/trips")
    @Transactional
    Snapshot request(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Request input) {
        UUID passenger=user(jwt);
        // Serialise retries per account before checking expiry or an existing ride.
        db.sql("SELECT id FROM users WHERE id=? FOR UPDATE").param(passenger).query(UUID.class).single();
        var prior=db.sql("SELECT id FROM trips WHERE passenger_id=? AND request_key=?")
            .params(passenger,input.requestKey()).query(UUID.class).optional();
        if (prior.isPresent()) {
            var trip=view(prior.get());
            if (!trip.quoteId().equals(input.quoteId())) throw error(CONFLICT);
            return trip;
        }
        if (db.sql("SELECT suspended FROM users WHERE id=?").param(passenger).query(Boolean.class).single()) throw error(FORBIDDEN);
        var id=db.sql("""
            INSERT INTO trips(passenger_id,quote_id,request_key,status)
            SELECT q.user_id,q.id,?,'REQUESTED' FROM quotes q
            JOIN categories c ON c.code=q.fare_snapshot->>'category'
            WHERE q.id=? AND q.user_id=? AND q.expires_at>clock_timestamp() AND c.enabled
            ON CONFLICT DO NOTHING RETURNING id
            """).params(input.requestKey(),input.quoteId(),passenger).query(UUID.class)
            .optional().orElseThrow(()->error(CONFLICT));
        db.sql("INSERT INTO trip_events(trip_id,status) VALUES (?,'REQUESTED'),(?,'SEARCHING')").params(id,id).update();
        db.sql("UPDATE trips SET status='SEARCHING' WHERE id=?").param(id).update();
        return view(id);
    }

    @GetMapping("/trips/{id}")
    Snapshot get(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id) {
        return view(db.sql("SELECT id FROM trips WHERE id=? AND passenger_id=?")
            .params(id,user(jwt)).query(UUID.class).optional().orElseThrow(()->error(NOT_FOUND)));
    }

    @GetMapping("/trips/current")
    Map<String,Snapshot> current(@AuthenticationPrincipal Jwt jwt) {
        return db.sql("SELECT id FROM trips WHERE passenger_id=? AND status NOT IN ('CANCELLED','COMPLETED')")
            .param(user(jwt)).query(UUID.class).optional().map(id->Map.of("trip",view(id))).orElse(Map.of());
    }

    private String category(UUID driver,boolean lock) {
        return db.sql("SELECT category FROM drivers WHERE approved AND user_id=?"+(lock?" FOR UPDATE":""))
            .param(driver).query(String.class).optional().orElseThrow(()->error(FORBIDDEN));
    }

    @PutMapping("/drivers/me/location")
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void update(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Ping ping) {
        UUID driver=user(jwt);
        String category=category(driver,true);
        var now=Instant.now();
        if (ping.observedAt().isBefore(now.minusSeconds(20)) || ping.observedAt().isAfter(now.plusSeconds(5)))
            throw error(UNPROCESSABLE_ENTITY);
        geo.update(category,new Proximity.Position(driver,ping.lon(),ping.lat()),ping.observedAt());
    }

    @DeleteMapping("/drivers/me/location")
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void offline(@AuthenticationPrincipal Jwt jwt) {
        UUID driver=user(jwt);
        geo.remove(category(driver,true),driver);
        db.sql("UPDATE trip_offers SET status='DECLINED' WHERE driver_id=? AND status='PENDING'")
            .param(driver).update();
    }

    @GetMapping("/drivers/me/dispatch")
    DriverState state(@AuthenticationPrincipal Jwt jwt) {
        UUID driver=user(jwt);
        String category=category(driver,false);
        boolean online=geo.fresh(category,driver);
        var offer=online ? db.sql("""
            SELECT o.id,o.expires_at,o.eta_seconds,q.total_cents,q.distance_m,
                   ST_Y(q.origin),ST_X(q.origin),ST_Y(q.destination),ST_X(q.destination)
            FROM trip_offers o JOIN trips t ON t.id=o.trip_id JOIN quotes q ON q.id=t.quote_id
            WHERE o.driver_id=? AND o.status='PENDING' AND o.expires_at>clock_timestamp()
            """).param(driver).query((r,i)->new Offer(r.getObject(1,UUID.class),r.getTimestamp(2).toInstant(),
                r.getInt(3),r.getLong(4),r.getInt(5),r.getDouble(6),r.getDouble(7),r.getDouble(8),r.getDouble(9)))
            .optional().orElse(null) : null;
        var active=db.sql("SELECT id FROM trips WHERE driver_id=? AND status NOT IN ('CANCELLED','COMPLETED')")
            .param(driver).query(UUID.class).optional().map(this::view).orElse(null);
        return new DriverState(category,online,offer,active);
    }

    @PostMapping("/drivers/me/offers/{id}/{action:accept|decline}")
    @Transactional
    Map<String,String> respond(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@PathVariable String action) {
        UUID driver=user(jwt);
        boolean accept=action.equals("accept");
        String status=accept?"ACCEPTED":"DECLINED";
        var trip=db.sql("SELECT trip_id FROM trip_offers WHERE id=? AND driver_id=?")
            .params(id,driver).query(UUID.class).optional().orElseThrow(()->error(NOT_FOUND));
        db.sql("SELECT id FROM trips WHERE id=? FOR UPDATE").param(trip).query(UUID.class).single();
        String category=category(driver,true);
        String previous=db.sql("SELECT status FROM trip_offers WHERE id=? FOR UPDATE").param(id).query(String.class).single();
        if (previous.equals(status)) return Map.of("status",status);
        if (accept && db.sql("SELECT suspended FROM users WHERE id=? FOR UPDATE").param(driver).query(Boolean.class).single()) throw error(FORBIDDEN);
        if (accept && !geo.fresh(category,driver)) throw error(CONFLICT);
        if (db.sql("""
            UPDATE trip_offers SET status=? WHERE id=? AND status='PENDING' AND expires_at>clock_timestamp()
            """).params(status,id).update()!=1) throw error(CONFLICT);
        if (accept) {
            if (db.sql("UPDATE trips SET driver_id=?,status='ACCEPTED' WHERE id=? AND status='SEARCHING'")
                .params(driver,trip).update()!=1) throw error(CONFLICT);
            geo.remove(category,driver);
            db.sql("UPDATE drivers SET accepted=accepted+1 WHERE user_id=?").param(driver).update();
            db.sql("INSERT INTO trip_events(trip_id,status) VALUES (?,'ACCEPTED')").param(trip).update();
        }
        return Map.of("status",status);
    }
}
