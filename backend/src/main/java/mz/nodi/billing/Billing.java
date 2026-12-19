package mz.nodi.billing;

import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public class Billing {
    private final JdbcClient db;
    private final boolean local;
    private final int bps;
    private final PaySuite gateway;

    Billing(JdbcClient db, PaySuite gateway, Environment env, @Value("${COMMISSION_BPS:1500}") int bps) {
        this.db = db;
        this.gateway = gateway;
        this.local = env.matchesProfiles("local");
        if (bps < 0 || bps > 10000) throw new IllegalArgumentException("Invalid commission");
        this.bps = bps;
    }

    record Choice(@NotNull @Pattern(regexp="CASH|MPESA|EMOLA") String method) {}
    record Receipt(@NotNull UUID reference, @Positive long gross, @NotNull String method) {}
    record Rating(@Min(1) @Max(5) int stars) {}
    record Ride(UUID passenger, UUID driver, String status, long gross) {}
    record Payment(UUID reference, String method, long gross, long commission, boolean paid, boolean sandbox) {}

    private Ride lock(UUID id, UUID user) {
        return db.sql("""
            SELECT passenger_id AS passenger,driver_id AS driver,status,
              CASE WHEN status='COMPLETED' THEN total_cents ELSE cancellation_cents END AS gross
            FROM trips t JOIN quotes q ON q.id=t.quote_id
            WHERE t.id=? AND ? IN (passenger_id,driver_id) FOR UPDATE OF t
            """).params(id,user).query(Ride.class).optional()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private Payment payment(UUID id) {
        return db.sql("""
            SELECT reference,method,gross,commission,paid_at IS NOT NULL AS paid,sandbox
            FROM payments WHERE trip_id=?
            """).param(id).query(Payment.class).optional()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT));
    }

    @PostMapping("/history/{id}/payment")
    @Transactional
    public Payment choose(java.security.Principal principal,@PathVariable UUID id,@Valid @RequestBody Choice choice) {
        UUID user=UUID.fromString(principal.getName());
        Ride ride=lock(id,user);
        if (!user.equals(ride.passenger())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (ride.gross()<=0 || !Set.of("COMPLETED","CANCELLED").contains(ride.status()))
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        PaymentProvider provider=PaymentProvider.forMethod(choice.method());
        provider.validate(local,gateway.enabled());
        db.sql("""
            INSERT INTO payments(trip_id,method,gross,commission,sandbox)
            VALUES (?,?,?,round(?::numeric * ? / 10000),?) ON CONFLICT(trip_id) DO NOTHING
            """).params(id,choice.method(),ride.gross(),ride.gross(),bps,provider.sandbox(local)).update();
        var result=payment(id);
        if (!result.method().equals(choice.method())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return result;
    }

    // The payment row and its unique reference are committed before contacting PaySuite.
    @PostMapping("/history/{id}/checkout")
    @Transactional
    public Map<String,String> checkout(java.security.Principal principal,@PathVariable UUID id) {
        UUID user=UUID.fromString(principal.getName());
        if (!gateway.enabled()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        if (!user.equals(lock(id,user).passenger())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        Payment pending=payment(id);
        if (pending.paid() || pending.sandbox() || pending.method().equals("CASH"))
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        String url=db.sql("SELECT checkout_url FROM payments WHERE trip_id=? AND checkout_url IS NOT NULL")
            .param(id).query(String.class).optional().orElseGet(()->{
                var checkout=gateway.create(new PaySuite.Order(pending.reference(),pending.gross(),pending.method()));
                db.sql("UPDATE payments SET provider_id=?,checkout_url=?,next_check=now() WHERE trip_id=?")
                    .params(checkout.id(),checkout.url(),id).update();
                return checkout.url();
            });
        return Map.of("url",url);
    }

    @PostMapping("/history/{id}/cash")
    @Transactional
    public Payment cash(java.security.Principal principal,@PathVariable UUID id) {
        UUID user=UUID.fromString(principal.getName());
        if (!user.equals(lock(id,user).driver())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (!payment(id).method().equals("CASH")) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return settle(id);
    }

    // Only the local simulator can impersonate a provider. No public webhook.
    @PostMapping("/history/{id}/simulate")
    @Transactional
    public Payment simulate(java.security.Principal principal,@PathVariable UUID id,@Valid @RequestBody Receipt receipt) {
        UUID user=UUID.fromString(principal.getName());
        if (!local || !user.equals(lock(id,user).passenger())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var pending=payment(id);
        if (!pending.sandbox() || !pending.reference().equals(receipt.reference()) ||
            !pending.method().equals(receipt.method()) || pending.gross()!=receipt.gross())
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        return settle(id);
    }

    private Payment settle(UUID id) {
        db.sql("UPDATE payments SET paid_at=now() WHERE trip_id=? AND paid_at IS NULL").param(id).update();
        return payment(id);
    }

    @PostMapping("/history/{id}/rating")
    @Transactional
    public Rating rate(java.security.Principal principal,@PathVariable UUID id,@Valid @RequestBody Rating rating) {
        UUID user=UUID.fromString(principal.getName());
        Ride ride=lock(id,user);
        if (!ride.status().equals("COMPLETED")) throw new ResponseStatusException(HttpStatus.CONFLICT);
        UUID recipient=user.equals(ride.driver())?ride.passenger():ride.driver();
        int inserted=db.sql("INSERT INTO ratings VALUES (?,?,?,?) ON CONFLICT DO NOTHING")
            .params(id,user,recipient,rating.stars()).update();
        if (inserted==0) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (recipient.equals(ride.driver())) {
            db.sql("SELECT user_id FROM drivers WHERE user_id=? FOR UPDATE").param(recipient).query(UUID.class).single();
            db.sql("UPDATE drivers SET rating=(SELECT avg(stars) FROM ratings WHERE recipient=? AND author IN (SELECT passenger_id FROM trips WHERE id=ratings.trip_id)) WHERE user_id=?")
                .params(recipient,recipient).update();
        }
        return rating;
    }

    @GetMapping("/history")
    public Map<String,Object> history(java.security.Principal principal,@RequestParam(defaultValue="false") boolean driver,
                                      @RequestParam(defaultValue="0") int offset) {
        UUID user=UUID.fromString(principal.getName());
        if (offset<0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var items=db.sql("""
            SELECT t.id,t.status,t.created_at AS date,q.distance_m AS metres,
              CASE WHEN t.status='COMPLETED' THEN q.total_cents ELSE t.cancellation_cents END AS gross,
              p.method,p.commission,p.reference,p.paid_at IS NOT NULL AS paid,p.sandbox,r.stars,EXISTS(SELECT FROM reports WHERE trip_id=t.id AND author=?) AS reported
            FROM trips t JOIN quotes q ON q.id=t.quote_id
            LEFT JOIN payments p ON p.trip_id=t.id LEFT JOIN ratings r ON r.trip_id=t.id AND r.author=?
            WHERE t.status IN ('COMPLETED','CANCELLED') AND
              CASE WHEN ? THEN driver_id ELSE passenger_id END=?
            ORDER BY t.created_at DESC,t.id LIMIT 20 OFFSET ?
            """).params(user,user,driver,user,offset).query().listOfRows();
        return Map.of("items",items,"simulation",local,"mobileMoney",gateway.enabled());
    }

    @GetMapping("/drivers/me/wallet")
    public Map<String,Object> wallet(java.security.Principal principal) {
        return db.sql("""
            SELECT sandbox,sum(gross) AS gross,sum(commission) AS commission,sum(net) AS net,
                   sum(delta) AS balance,coalesce(sum(gross) FILTER (WHERE method='CASH'),0) AS cash
            FROM driver_ledger WHERE driver_id=? GROUP BY sandbox ORDER BY sandbox
            """).param(UUID.fromString(principal.getName())).query().listOfRows().stream()
            .collect(java.util.stream.Collectors.toMap(row->Boolean.TRUE.equals(row.get("sandbox"))?"simulation":"cash",row->row));
    }
}
