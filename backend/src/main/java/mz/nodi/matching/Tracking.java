package mz.nodi.matching;

import java.time.Instant;
import java.util.*;
import jakarta.validation.Valid;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClientException;
import static org.springframework.http.HttpStatus.*;

@RestController
class Tracking {
    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final RoadTimes roads;
    Tracking(JdbcClient db,TransactionTemplate tx,RoadTimes roads) {
        this.db=db; this.tx=tx; this.roads=roads;
    }

    record Target(String status,double lon,double lat) {}
    @PutMapping("/api/v1/drivers/me/trips/{id}/location")
    @ResponseStatus(NO_CONTENT)
    void track(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@RequestBody @Valid Trips.Ping p) {
        UUID driver=UUID.fromString(jwt.getSubject());
        Instant now=Instant.now();
        if (p.observedAt().isBefore(now.minusSeconds(20)) || p.observedAt().isAfter(now.plusSeconds(5)))
            throw new ResponseStatusException(UNPROCESSABLE_ENTITY);
        var target=db.sql("""
            SELECT t.status,ST_X(dest),ST_Y(dest) FROM trips t JOIN quotes q ON q.id=t.quote_id
            CROSS JOIN LATERAL (SELECT CASE WHEN t.status='IN_PROGRESS' THEN q.destination ELSE q.origin END dest) point
            WHERE t.id=? AND t.driver_id=? AND t.status NOT IN ('COMPLETED','CANCELLED')
            """).params(id,driver).query((r,i)->new Target(r.getString(1),r.getDouble(2),r.getDouble(3)))
            .optional().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        Integer eta=null;
        try {
            eta=roads.matrix(List.of(new Proximity.Position(driver,p.lon(),p.lat())),target.lon(),target.lat()).get(driver);
        } catch(RestClientException | IllegalStateException ignored) {
            // Preserve the GPS update when the routing service is unavailable.
        }
        final Integer seconds=eta;
        tx.executeWithoutResult(ignored->{
            if(db.sql("SELECT id FROM trips WHERE id=? AND driver_id=? AND status=? FOR UPDATE")
                .params(id,driver,target.status()).query(UUID.class).optional().isEmpty()) return;
            var time=p.observedAt().atOffset(java.time.ZoneOffset.UTC);
            db.sql("""
                INSERT INTO trip_events(trip_id,status,actor,kind,lat,lon,observed_at,eta_seconds)
                SELECT ?,?,?,'driver.location',?,?,?,? WHERE NOT EXISTS
                    (SELECT FROM trip_events WHERE trip_id=? AND kind='driver.location' AND observed_at>=?)
                """).params(id,target.status(),driver,p.lat(),p.lon(),time,seconds,id,time).update();
        });
    }
}
