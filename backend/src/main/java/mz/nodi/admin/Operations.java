package mz.nodi.admin;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
public class Operations {
    final JdbcClient db;
    Operations(JdbcClient db) { this.db=db; }

    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(CONFLICT)
    void conflict() {}

    void audit(Principal actor,String action,Object target,int changed) {
        if(changed!=1) throw new ResponseStatusException(CONFLICT);
        db.sql("INSERT INTO admin_actions(actor,action,target) VALUES(?,?,?)")
            .params(UUID.fromString(actor.getName()),action,target.toString()).update();
    }

    @GetMapping("/admin/live")
    Map<String,Object> live() {
        return Map.of("items",db.sql("""
            SELECT t.id,t.status,q.total_cents,c.name AS category,
              ST_X(q.origin) AS x,ST_Y(q.origin) AS y,ST_X(q.destination) AS dx,ST_Y(q.destination) AS dy,
              p.lon,p.lat,p.observed_at,u.display_name AS driver
            FROM trips t JOIN quotes q ON t.quote_id=q.id JOIN fares f ON f.id=q.fare_id
            JOIN categories c ON c.code=f.category LEFT JOIN users u ON u.id=t.driver_id
            LEFT JOIN LATERAL (SELECT lon,lat,observed_at FROM trip_events WHERE trip_id=t.id
              AND kind='driver.location' ORDER BY observed_at DESC LIMIT 1) p ON true
            WHERE t.status NOT IN ('COMPLETED','CANCELLED') ORDER BY t.created_at DESC
            """).query().listOfRows());
    }

    @GetMapping("/admin/summary")
    Map<String,Object> summary(@RequestParam(defaultValue="7") int days) {
        if(!Set.of(7,30,90).contains(days)) throw new ResponseStatusException(BAD_REQUEST);
        return Map.of("totals",db.sql("""
            SELECT (SELECT count(*) FROM users) AS users,
              (SELECT count(*) FROM drivers WHERE approved) AS drivers,
              (SELECT count(*) FROM vehicles WHERE state='PENDING') AS pending,
              (SELECT count(*) FROM reports WHERE handled_at IS NULL) AS reports
            """).query().singleRow(),
            "daily",db.sql("""
            WITH calendar AS (SELECT (now() AT TIME ZONE 'Africa/Maputo')::date-i AS day FROM generate_series(0,?-1) i),
            rides AS (SELECT (created_at AT TIME ZONE 'Africa/Maputo')::date AS day,
              count(*) FILTER(WHERE status='COMPLETED') AS completed,
              count(*) FILTER(WHERE status='CANCELLED') AS cancelled FROM trips GROUP BY 1),
            money AS (SELECT (paid_at AT TIME ZONE 'Africa/Maputo')::date AS day,
              sum(gross) FILTER(WHERE NOT sandbox) AS gross,sum(commission) FILTER(WHERE NOT sandbox) AS fee,
              sum(net) FILTER(WHERE NOT sandbox) AS net,sum(gross) FILTER(WHERE sandbox) AS simulated
              FROM driver_ledger GROUP BY 1)
            SELECT day::text,coalesce(completed,0) AS completed,coalesce(cancelled,0) AS cancelled,
              coalesce(gross,0) AS gross,coalesce(fee,0) AS fee,coalesce(net,0) AS net,coalesce(simulated,0) AS simulated
            FROM calendar LEFT JOIN rides USING(day) LEFT JOIN money USING(day) ORDER BY day
            """).param(days).query().listOfRows());
    }

    @GetMapping("/admin/users")
    Map<String,Object> users(@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="0") int offset) {
        if(offset<0 || search.length()>80) throw new ResponseStatusException(BAD_REQUEST);
        return Map.of("items",db.sql("""
            SELECT u.id,display_name,phone,suspended,d.category,d.rating,d.approved,
              EXISTS(SELECT FROM user_roles WHERE user_id=u.id AND role='ADMIN') AS admin
            FROM users u LEFT JOIN drivers d ON d.user_id=u.id
            WHERE strpos(lower(display_name||' '||phone),lower(?))>0 ORDER BY display_name,u.id LIMIT 50 OFFSET ?
            """).params(search,offset).query().listOfRows());
    }

    record Flag(@NotNull Boolean enabled) {}
    @PostMapping("/admin/users/{id}")
    @Transactional
    public void user(Principal actor,@PathVariable UUID id,@Valid @RequestBody Flag input) {
        audit(actor,input.enabled()?"RESUME":"SUSPEND",id,db.sql("""
            UPDATE users SET suspended=? WHERE id=? AND NOT EXISTS
              (SELECT FROM user_roles WHERE user_id=users.id AND role='ADMIN')
            """).params(!input.enabled(),id).update());
    }

    record Complaint(@NotBlank @Size(max=800) String message) {}
    @PostMapping("/history/{id}/report")
    void report(Principal actor,@PathVariable UUID id,@Valid @RequestBody Complaint input) {
        UUID user=UUID.fromString(actor.getName());
        if(db.sql("""
            INSERT INTO reports(trip_id,author,message) SELECT id,?,? FROM trips
            WHERE id=? AND ? IN (passenger_id,driver_id) AND status IN ('COMPLETED','CANCELLED')
            """).params(user,input.message(),id,user).update()!=1) throw new ResponseStatusException(NOT_FOUND);
    }

    @GetMapping("/admin/reports")
    Map<String,Object> reports() {
        return Map.of("items",db.sql("""
            SELECT r.*,u.display_name AS handler FROM reports r LEFT JOIN users u ON u.id=r.handled_by
            ORDER BY handled_at NULLS FIRST,created DESC
            """).query().listOfRows());
    }

    record Resolution(@NotBlank @Size(max=500) String resolution) {}
    @PostMapping("/admin/reports/{id}")
    @Transactional
    public void resolve(Principal actor,@PathVariable UUID id,@Valid @RequestBody Resolution input) {
        audit(actor,"RESOLVE",id,db.sql("""
            UPDATE reports SET resolution=?,handled_by=?,handled_at=now() WHERE id=? AND handled_at IS NULL
            """).params(input.resolution(),UUID.fromString(actor.getName()),id).update());
    }

    @GetMapping("/admin/settings")
    Map<String,Object> settings() {
        return Map.of("categories",db.sql("SELECT * FROM categories ORDER BY name").query().listOfRows(),
            "zones",db.sql("""
                SELECT id,name,priority,ST_XMin(boundary) AS west,ST_XMax(boundary) AS east,
                ST_YMin(boundary) AS south,ST_YMax(boundary) AS north FROM zones ORDER BY priority DESC,id
                """).query().listOfRows(),
            "fares",db.sql("SELECT * FROM fares ORDER BY zone_id,category,start_hour").query().listOfRows(),
            "promotions",db.sql("SELECT code,percent,enabled,until_date::text AS expires FROM promotions ORDER BY code").query().listOfRows());
    }

    record Category(@NotNull @Pattern(regexp="[A-Z0-9_]{2,20}") String code,@NotBlank @Size(max=40) String name,@NotNull Boolean enabled) {}
    @PostMapping("/admin/categories")
    @Transactional
    public void category(Principal actor,@RequestBody @Valid Category c) {
        audit(actor,"CATEGORY",c.code(),db.sql("""
            INSERT INTO categories VALUES(?,?,?) ON CONFLICT(code) DO UPDATE SET name=excluded.name,enabled=excluded.enabled
            """).params(c.code(),c.name(),c.enabled()).update());
    }

    record Zone(Integer id,@NotBlank @Size(max=60) String name,@Min(0) @Max(1000) int priority,
                double west,double east,double south,double north) {}
    @PostMapping("/admin/zones")
    @Transactional
    public void zone(Principal actor,@RequestBody @Valid Zone z) {
        if(!(32.32<=z.west() && z.west()<z.east() && z.east()<=32.77 &&
            -26.08<=z.south() && z.south()<z.north() && z.north()<=-25.72)) throw new ResponseStatusException(BAD_REQUEST);
        String boundary="ST_MakeEnvelope(?,?,?,?,4326)";
        int count=z.id()==null? db.sql("INSERT INTO zones(name,priority,boundary) VALUES(?,?,"+boundary+")")
            .params(z.name(),z.priority(),z.west(),z.south(),z.east(),z.north()).update():
            db.sql("UPDATE zones SET name=?,priority=?,boundary="+boundary+" WHERE id=?")
            .params(z.name(),z.priority(),z.west(),z.south(),z.east(),z.north(),z.id()).update();
        audit(actor,"ZONE",z.name(),count);
    }

    record Fare(@NotBlank String category,@Positive int zone_id,@Min(0) @Max(23) int start_hour,@Max(24) int end_hour,
        @Min(0) @Max(10000000) int base_cents,@Min(0) @Max(10000000) int km_cents,@Min(0) @Max(10000000) int minute_cents,
        @Positive @Max(10000000) int minimum_cents,@Min(0) @Max(10000000) int cancellation_cents,
        @NotNull @DecimalMin("0.01") @DecimalMax("10") @Digits(integer=2,fraction=2) BigDecimal multiplier) {}
    @PostMapping("/admin/fares")
    @Transactional
    public void fare(Principal actor,@Valid @RequestBody Fare f) {
        if(f.end_hour()<=f.start_hour()) throw new ResponseStatusException(BAD_REQUEST);
        audit(actor,"FARE",f.category()+"/"+f.zone_id()+"/"+f.start_hour(),db.sql("""
            INSERT INTO fares(category,zone_id,start_hour,end_hour,base_cents,km_cents,minute_cents,minimum_cents,cancellation_cents,multiplier)
            VALUES(?,?,?,?,?,?,?,?,?,?) ON CONFLICT(category,zone_id,start_hour) DO UPDATE SET end_hour=excluded.end_hour,
            base_cents=excluded.base_cents,km_cents=excluded.km_cents,minute_cents=excluded.minute_cents,
            minimum_cents=excluded.minimum_cents,cancellation_cents=excluded.cancellation_cents,multiplier=excluded.multiplier
            """).params(f.category(),f.zone_id(),f.start_hour(),f.end_hour(),f.base_cents(),f.km_cents(),
                f.minute_cents(),f.minimum_cents(),f.cancellation_cents(),f.multiplier()).update());
    }

    record Coupon(@NotNull @Pattern(regexp="[A-Z0-9_-]{3,20}") String code,@Min(1) @Max(90) int percent,
                  @NotNull Boolean enabled,@NotNull LocalDate expires) {}
    @PostMapping("/admin/promotions")
    @Transactional
    public void coupon(Principal actor,@Valid @RequestBody Coupon c) {
        audit(actor,"PROMOTION",c.code(),db.sql("""
            INSERT INTO promotions VALUES(?,?,?,?) ON CONFLICT(code) DO UPDATE SET percent=excluded.percent,
            enabled=excluded.enabled,until_date=excluded.until_date
            """).params(c.code(),c.percent(),c.enabled(),c.expires()).update());
    }
}
