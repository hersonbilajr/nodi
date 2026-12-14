package mz.nodi.live;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
class LiveTrips {
    private final JdbcClient db;
    private final SecureRandom random=new SecureRandom();
    LiveTrips(JdbcClient db) { this.db=db; }

    record Ride(UUID id,UUID passenger,UUID driver,String status,int fee,int tariff,
                double pickupLat,double pickupLon,double destinationLat,double destinationLon) {
        boolean ended() {return status.equals("CANCELLED") || status.equals("COMPLETED");}
        boolean paired() {return driver!=null && !ended();}
    }
    record Command(@NotNull UUID nonce,@NotBlank String action,@Size(max=500) String message,@Min(0) Integer expectedFee) {}
    record Share(@NotBlank @Size(max=100) String token) {}
    record Event(long id,String type,String status,String reason,boolean mine,String message,Instant at) {}
    record Location(double lat,double lon,Instant observedAt,Integer etaSeconds) {}
    record State(String status,int cancellationCents,int cancellationQuoteCents,String phone,String driverName,
                 double pickupLat,double pickupLon,double destinationLat,double destinationLon,
                 Location location,List<Event> events) {}

    private Ride ride(UUID id,UUID actor,boolean lock) {
        return db.sql("""
            SELECT t.id,t.passenger_id,t.driver_id,t.status,t.cancellation_cents,
              coalesce((q.fare_snapshot->>'cancellation_cents')::int,0),
              ST_Y(q.origin),ST_X(q.origin),ST_Y(q.destination),ST_X(q.destination)
            FROM trips t JOIN quotes q ON q.id=t.quote_id
            WHERE t.id=? AND (t.passenger_id=? OR t.driver_id=?)
            """+(lock?" FOR UPDATE OF t":"")).params(id,actor,actor)
            .query((r,i)->new Ride(id,r.getObject(2,UUID.class),r.getObject(3,UUID.class),r.getString(4),
                r.getInt(5),r.getInt(6),r.getDouble(7),r.getDouble(8),r.getDouble(9),r.getDouble(10)))
            .optional().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
    }

    private Location position(UUID id) {
        return db.sql("""
            SELECT lat,lon,observed_at,eta_seconds FROM trip_events
            WHERE trip_id=? AND kind='driver.location' AND observed_at>clock_timestamp()-interval '20 seconds'
            ORDER BY observed_at DESC LIMIT 1
            """).param(id).query((r,i)->new Location(r.getDouble(1),r.getDouble(2),
                r.getTimestamp(3).toInstant(),r.getObject(4,Integer.class))).optional().orElse(null);
    }

    private int price(Ride t,UUID actor) {
        return actor.equals(t.passenger()) && Set.of("DRIVER_ARRIVING","ARRIVED").contains(t.status())?t.tariff():0;
    }

    @GetMapping("/live/{id}")
    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    State read(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@RequestParam(defaultValue="0") @Min(0) long after) {
        UUID actor=UUID.fromString(jwt.getSubject());
        var t=ride(id,actor,false);
        var events=db.sql("""
            SELECT id,kind,status,reason,actor=?,message,created_at FROM trip_events
            WHERE trip_id=? AND id>? ORDER BY id LIMIT 100
            """).params(actor,id,after).query((r,i)->new Event(r.getLong(1),r.getString(2),
              r.getString(3),r.getString(4),r.getBoolean(5),r.getString(6),r.getTimestamp(7).toInstant())).list();
        String phone=t.paired()?db.sql("SELECT phone FROM users WHERE id=?")
            .param(actor.equals(t.driver())?t.passenger():t.driver()).query(String.class).single():null;
        return new State(t.status(),t.fee(),price(t,actor),phone,
            t.paired()?db.sql("SELECT display_name FROM users WHERE id=?").param(t.driver()).query(String.class).single():null,
            t.pickupLat(),t.pickupLon(),
            t.destinationLat(),t.destinationLon(),t.paired()?position(id):null,events);
    }

    private static final Map<String,String> NEXT=Map.of("ACCEPTED","DRIVER_ARRIVING","DRIVER_ARRIVING","ARRIVED",
        "ARRIVED","IN_PROGRESS","IN_PROGRESS","COMPLETED");

    @PostMapping("/live/{id}/commands")
    @Transactional
    Map<String,Object> command(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@Valid @RequestBody Command cmd) {
        UUID actor=UUID.fromString(jwt.getSubject());
        var t=ride(id,actor,true);
        String kind=switch(cmd.action()) {
            case "CHAT" -> "chat.message";
            case "SOS" -> "trip.sos";
            default -> "trip.status_changed";
        };
        var prior=db.sql("""
            SELECT id,kind,status,message FROM trip_events WHERE trip_id=? AND actor=? AND nonce=?
            """).params(id,actor,cmd.nonce()).query((r,i)->{
                if(!kind.equals(r.getString(2)) || (kind.equals("trip.status_changed") && !cmd.action().equals(r.getString(3)))
                    || !Objects.equals(cmd.message(),r.getString(4))) throw new ResponseStatusException(CONFLICT);
                return r.getLong(1);
            }).optional();
        if (prior.isPresent()) return Map.of("eventId",prior.get(),"status",t.status(),"cancellationCents",t.fee());
        if (t.ended()) throw new ResponseStatusException(CONFLICT);
        String status=t.status(),reason=null;
        int fee=0;
        if (!kind.equals("chat.message") && cmd.message()!=null) throw new ResponseStatusException(BAD_REQUEST);
        if (kind.equals("trip.status_changed")) {
            if (cmd.action().equals("CANCELLED")) {
                if (status.equals("IN_PROGRESS")) throw new ResponseStatusException(CONFLICT);
                fee=price(t,actor);
                if(cmd.expectedFee()!=null && cmd.expectedFee()!=fee) throw new ResponseStatusException(CONFLICT);
                reason=actor.equals(t.passenger())?"PASSENGER":"DRIVER";
                db.sql("UPDATE trip_offers SET status='EXPIRED' WHERE trip_id=? AND status='PENDING'").param(id).update();
            } else {
                if (!actor.equals(t.driver())) throw new ResponseStatusException(FORBIDDEN);
                if (!cmd.action().equals(NEXT.get(status))) throw new ResponseStatusException(CONFLICT);
            }
            status=cmd.action();
            db.sql("UPDATE trips SET status=?,cancellation_cents=? WHERE id=?").params(status,fee,id).update();
            if (Set.of("COMPLETED","CANCELLED").contains(status))
                db.sql("DELETE FROM trip_shares WHERE trip_id=?").param(id).update();
        } else {
            if (!t.paired()) throw new ResponseStatusException(CONFLICT);
            if (kind.equals("chat.message") && (cmd.message()==null || cmd.message().isBlank()))
                throw new ResponseStatusException(BAD_REQUEST);
        }
        long event=db.sql("""
            INSERT INTO trip_events(trip_id,status,kind,actor,nonce,message,reason)
            VALUES (?,?,?,?,?,?,?) RETURNING id
            """).params(id,status,kind,actor,cmd.nonce(),cmd.message(),reason).query(Long.class).single();
        if (cmd.action().equals("SOS")) db.sql("INSERT INTO sos_events(event_id) VALUES (?)").param(event).update();
        return Map.of("eventId",event,"status",status,"cancellationCents",fee);
    }

    private String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch(NoSuchAlgorithmException e) {throw new IllegalStateException(e);}
    }

    @PostMapping("/live/{id}/share")
    @Transactional
    Map<String,String> share(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id) {
        var actor=UUID.fromString(jwt.getSubject());
        var t=ride(id,actor,true);
        if (!actor.equals(t.passenger())) throw new ResponseStatusException(FORBIDDEN);
        if (!t.paired()) throw new ResponseStatusException(CONFLICT);
        byte[] bytes=new byte[32]; random.nextBytes(bytes);
        var token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.sql("""
            INSERT INTO trip_shares VALUES (?,?,now()+interval '2 hours')
            ON CONFLICT(trip_id) DO UPDATE SET token_hash=excluded.token_hash,expires_at=excluded.expires_at
            """).params(id,digest(token)).update();
        return Map.of("token",token);
    }

    @DeleteMapping("/live/{id}/share")
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void revoke(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id) {
        var actor=UUID.fromString(jwt.getSubject());
        if(!actor.equals(ride(id,actor,true).passenger())) throw new ResponseStatusException(FORBIDDEN);
        db.sql("DELETE FROM trip_shares WHERE trip_id=?").param(id).update();
    }

    record PublicTrip(String status,Location location) {}
    @PostMapping("/shared")
    PublicTrip shared(@Valid @RequestBody Share share) {
        var row=db.sql("""
            SELECT t.id,t.status FROM trip_shares s JOIN trips t ON t.id=s.trip_id
            WHERE token_hash=? AND expires_at>now() AND t.status NOT IN ('COMPLETED','CANCELLED')
            """).param(digest(share.token())).query((r,i)->Map.entry(r.getObject(1,UUID.class),r.getString(2)))
            .optional().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        return new PublicTrip(row.getValue(),position(row.getKey()));
    }

    @GetMapping("/admin/sos")
    Map<String,Object> alerts() {
        return Map.of("items",db.sql("""
            SELECT s.event_id AS id,e.trip_id AS trip,e.created_at AS reported,u.display_name AS name,
              u.phone,p.lat,p.lon,p.observed_at AS observed FROM sos_events s
            JOIN trip_events e ON e.id=s.event_id JOIN users u ON u.id=e.actor
            LEFT JOIN LATERAL (SELECT lat,lon,observed_at FROM trip_events
              WHERE trip_id=e.trip_id AND kind='driver.location' AND id<e.id ORDER BY id DESC LIMIT 1) p ON true
            WHERE acknowledged_at IS NULL ORDER BY e.id DESC LIMIT 100
            """).query().listOfRows());
    }

    @PostMapping("/admin/sos/{event}/ack")
    @ResponseStatus(NO_CONTENT)
    void ack(@AuthenticationPrincipal Jwt jwt,@PathVariable long event) {
        db.sql("""
            UPDATE sos_events SET acknowledged_at=clock_timestamp(),acknowledged_by=?
            WHERE event_id=? AND acknowledged_at IS NULL
            """).params(UUID.fromString(jwt.getSubject()),event).update();
    }
}
