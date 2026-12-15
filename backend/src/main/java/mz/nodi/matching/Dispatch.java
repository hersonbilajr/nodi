package mz.nodi.matching;

import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@EnableScheduling
public class Dispatch {
    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final Proximity geo;
    private final RoadTimes roads;
    private final double radius;
    private final int top;
    private final boolean automatic;
    private record Search(UUID id, UUID passenger,String category,double lon,double lat,int attempts) {}
    private record Candidate(UUID id,double rating,double rate) {
        double score(int seconds) { return seconds + 30*(5-rating) + 60*(1-rate); }
    }

    Dispatch(JdbcClient db, TransactionTemplate tx, Proximity geo, RoadTimes roads,
             @Value("${MATCH_RADIUS_KM:5}") double radius,@Value("${MATCH_TOP_N:3}") int top,
             @Value("${MATCH_AUTOMATIC:true}") boolean automatic) {
        if (!(radius>0 && radius<=50 && top>=1 && top<=20)) throw new IllegalArgumentException("Invalid match settings");
        this.db=db; this.tx=tx; this.geo=geo; this.roads=roads;
        this.radius=radius; this.top=top; this.automatic=automatic;
    }

    @Scheduled(fixedDelay=500)
    void tick() { if (automatic) dispatch(); }

    public void dispatch() {
        db.sql("""
            UPDATE trip_offers SET status='EXPIRED' WHERE status='PENDING' AND expires_at<=clock_timestamp()
            """).update();
        var searches=db.sql("""
            SELECT t.id,t.passenger_id,q.fare_snapshot->>'category',ST_X(q.origin),ST_Y(q.origin),
                   (SELECT count(*) FROM trip_offers WHERE trip_id=t.id)
            FROM trips t JOIN quotes q ON t.quote_id=q.id
            WHERE t.status='SEARCHING' AND NOT EXISTS
                (SELECT FROM trip_offers WHERE trip_id=t.id AND status='PENDING')
            ORDER BY t.created_at
            """).query((r,i)->new Search(r.getObject(1,UUID.class),r.getObject(2,UUID.class),
                r.getString(3),r.getDouble(4),r.getDouble(5),r.getInt(6))).list();
        for (var search:searches) {
            try {
                if (!finishIfNeeded(search)) offer(search);
            } catch (RuntimeException ex) {
                // Retry persisted searches without logging positions or the OSRM request URL.
                LoggerFactory.getLogger(Dispatch.class).warn("Dispatch retry: {}",ex.getClass().getSimpleName());
            }
        }
    }

    private boolean finishIfNeeded(Search s) {
        return db.sql("""
            WITH ended AS (
              UPDATE trips SET status='CANCELLED' WHERE id=? AND status='SEARCHING'
              AND (? >= ? OR created_at <= clock_timestamp()-interval '60 seconds')
              AND NOT EXISTS (SELECT FROM trip_offers WHERE trip_id=trips.id AND status='PENDING')
              RETURNING id
            ) INSERT INTO trip_events(trip_id,status,reason) SELECT id,'CANCELLED','NO_DRIVER' FROM ended
            """).params(s.id(),s.attempts(),top).update()>0;
    }

    private void offer(Search s) {
        var positions=geo.nearby(s.category(),s.lon(),s.lat(),radius);
        if (positions.isEmpty()) return;
        var candidates=new HashMap<UUID,Candidate>();
        db.sql("""
            SELECT d.user_id,d.rating,(accepted+1.0)/(offered+1.0)
            FROM drivers d JOIN user_roles u ON u.user_id=d.user_id AND u.role='DRIVER'
            WHERE d.approved AND NOT EXISTS (SELECT FROM users WHERE id=d.user_id AND suspended) AND category=:category AND d.user_id<>:passenger AND d.user_id IN (:ids)
            AND NOT EXISTS (SELECT FROM trips WHERE driver_id=d.user_id AND status NOT IN ('CANCELLED','COMPLETED'))
            AND NOT EXISTS (SELECT FROM trip_offers WHERE driver_id=d.user_id AND (trip_id=:trip OR status='PENDING'))
            """).param("category",s.category()).param("passenger",s.passenger()).param("trip",s.id())
            .param("ids",positions.stream().map(Proximity.Position::id).toList())
            .query((r,i)->new Candidate(r.getObject(1,UUID.class),r.getDouble(2),r.getDouble(3)))
            .list().forEach(c->candidates.put(c.id(),c));
        var pool=positions.stream().filter(p->candidates.containsKey(p.id())).limit(32).toList();
        if (pool.isEmpty()) return;
        // Do not hold database locks while waiting for routing.
        var eta=roads.matrix(pool,s.lon(),s.lat());
        var best=eta.keySet().stream().min(Comparator
            .comparingDouble((UUID id)->candidates.get(id).score(eta.get(id))).thenComparing(UUID::compareTo));
        best.ifPresent(driver->tx.executeWithoutResult(ignored->reserve(s,driver,eta.get(driver))));
    }

    private void reserve(Search s,UUID driver,int eta) {
        if (db.sql("SELECT id FROM trips WHERE id=? AND status='SEARCHING' FOR UPDATE SKIP LOCKED")
            .param(s.id()).query(UUID.class).optional().isEmpty()) return;
        if (db.sql("SELECT user_id FROM drivers WHERE user_id=? AND category=? AND approved FOR UPDATE SKIP LOCKED")
            .params(driver,s.category()).query(UUID.class).optional().isEmpty()) return;
        if (!geo.fresh(s.category(),driver)) return;
        int inserted=db.sql("""
            INSERT INTO trip_offers(trip_id,driver_id,eta_seconds)
            SELECT ?,?,? WHERE NOT EXISTS (SELECT FROM trips WHERE driver_id=? AND status NOT IN ('CANCELLED','COMPLETED'))
              AND (SELECT count(*) FROM trip_offers WHERE trip_id=?)=?
              AND EXISTS (SELECT FROM trips WHERE id=? AND created_at>clock_timestamp()-interval '60 seconds')
            ON CONFLICT DO NOTHING
            """).params(s.id(),driver,eta,driver,s.id(),s.attempts(),s.id()).update();
        if (inserted==1) db.sql("UPDATE drivers SET offered=offered+1 WHERE user_id=?").param(driver).update();
    }
}
